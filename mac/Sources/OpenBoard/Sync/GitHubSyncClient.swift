import Foundation

nonisolated struct RemoteSyncFile: Sendable {
    let content: String
    let sha: String
    let etag: String?
}

nonisolated enum RemoteFetchResult: Sendable {
    case notModified
    case notFound
    case modified(RemoteSyncFile)
}

nonisolated enum GitHubSyncError: LocalizedError, Sendable {
    case invalidRepository
    case unauthorized
    case forbidden(String)
    case repositoryNotFound
    case conflict
    case offline
    case badResponse(Int, String)
    case decodeFailed(String)

    var errorDescription: String? {
        switch self {
        case .invalidRepository:
            "Enter a GitHub repository in owner/repo format."
        case .unauthorized:
            "GitHub rejected the Personal Access Token. Check that it is valid and has Contents read/write access."
        case .forbidden(let detail):
            detail.isEmpty
                ? "GitHub denied access to this repository. Ensure the token has Contents read/write permission."
                : "GitHub denied access: \(detail)"
        case .repositoryNotFound:
            "Repository not found, or the token does not have access to it."
        case .conflict:
            "The remote file changed while syncing. Retrying merge…"
        case .offline:
            "You appear to be offline. Changes are saved locally and will sync when you reconnect."
        case .badResponse(let code, let message):
            message.isEmpty ? "GitHub API returned HTTP \(code)." : "GitHub API error (\(code)): \(message)"
        case .decodeFailed(let detail):
            "Could not read the remote sync file: \(detail)"
        }
    }
}

/// Pure `URLSession` client for reading and writing `openboard.enc.json` via the GitHub Contents API.
nonisolated struct GitHubSyncClient: Sendable {
    static let filePath = "openboard.enc.json"
    private let session: URLSession

    init(session: URLSession = .shared) {
        self.session = session
    }

    static func parseRepo(_ raw: String) throws -> (owner: String, repo: String) {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let parts = trimmed.split(separator: "/").map(String.init)
        guard parts.count == 2, !parts[0].isEmpty, !parts[1].isEmpty else {
            throw GitHubSyncError.invalidRepository
        }
        return (parts[0], parts[1])
    }

    /// Verifies that the repository exists and is reachable with the provided PAT.
    func testConnection(repo: String, token: String) async throws -> String {
        let (owner, name) = try Self.parseRepo(repo)
        guard let url = URL(string: "https://api.github.com/repos/\(owner)/\(name)") else {
            throw GitHubSyncError.invalidRepository
        }
        let (data, response) = try await perform(request(url: url, method: "GET", token: token))
        try validateStatus(response.statusCode, data: data, missingMeansRepoNotFound: true)
        struct RepoInfo: Decodable {
            let full_name: String
            let `private`: Bool
        }
        if let info = try? JSONDecoder().decode(RepoInfo.self, from: data) {
            let visibility = info.private ? "private" : "public"
            return "Connected to \(info.full_name) (\(visibility))."
        }
        return "Connected to \(owner)/\(name)."
    }

    /// Fetches `openboard.enc.json` from the repository. Returns `nil` if the file does not exist yet (404).
    func fetchFile(repo: String, token: String) async throws -> RemoteSyncFile? {
        switch try await fetchFileIfChanged(repo: repo, token: token, ifNoneMatch: nil) {
        case .modified(let file):
            return file
        case .notFound, .notModified:
            return nil
        }
    }

    /// Conditionally fetches `openboard.enc.json` using `If-None-Match` (ETag) so unchanged polls
    /// return HTTP 304 without downloading, decoding, or consuming GitHub API rate limit.
    func fetchFileIfChanged(repo: String, token: String, ifNoneMatch: String?) async throws -> RemoteFetchResult {
        let (owner, name) = try Self.parseRepo(repo)
        guard let url = URL(string: "https://api.github.com/repos/\(owner)/\(name)/contents/\(Self.filePath)") else {
            throw GitHubSyncError.invalidRepository
        }
        var req = request(url: url, method: "GET", token: token)
        if let etag = ifNoneMatch?.trimmingCharacters(in: .whitespacesAndNewlines), !etag.isEmpty {
            req.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        let (data, response) = try await perform(req)
        if response.statusCode == 304 {
            return .notModified
        }
        if response.statusCode == 404 {
            return .notFound
        }
        try validateStatus(response.statusCode, data: data, missingMeansRepoNotFound: false)
        struct ContentsResponse: Decodable {
            let content: String?
            let sha: String
            let encoding: String?
        }
        let decoded: ContentsResponse
        do {
            decoded = try JSONDecoder().decode(ContentsResponse.self, from: data)
        } catch {
            throw GitHubSyncError.decodeFailed(error.localizedDescription)
        }
        guard let encoded = decoded.content else {
            throw GitHubSyncError.decodeFailed("Missing file content in GitHub response.")
        }
        let cleaned = encoded.replacingOccurrences(of: "\n", with: "").replacingOccurrences(of: "\r", with: "")
        guard let rawData = Data(base64Encoded: cleaned),
              let content = String(data: rawData, encoding: .utf8) else {
            throw GitHubSyncError.decodeFailed("Remote file is not valid base64 UTF-8.")
        }
        let etag = response.value(forHTTPHeaderField: "ETag")
        return .modified(RemoteSyncFile(content: content, sha: decoded.sha, etag: etag))
    }

    /// Writes `openboard.enc.json` to the repository using optimistic concurrency (`sha`).
    /// Returns the new blob SHA. Throws `GitHubSyncError.conflict` on HTTP 409.
    func putFile(
        repo: String,
        token: String,
        content: String,
        sha: String?,
        message: String = "Sync encrypted OpenBoard snapshot"
    ) async throws -> String {
        let (owner, name) = try Self.parseRepo(repo)
        guard let url = URL(string: "https://api.github.com/repos/\(owner)/\(name)/contents/\(Self.filePath)") else {
            throw GitHubSyncError.invalidRepository
        }
        struct PutBody: Encodable {
            let message: String
            let content: String
            let sha: String?
        }
        let body = PutBody(
            message: message,
            content: Data(content.utf8).base64EncodedString(),
            sha: sha
        )
        var req = request(url: url, method: "PUT", token: token)
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONEncoder().encode(body)

        let (data, response) = try await perform(req)
        if response.statusCode == 409 {
            throw GitHubSyncError.conflict
        }
        try validateStatus(response.statusCode, data: data, missingMeansRepoNotFound: true)
        struct PutResponse: Decodable {
            struct ContentInfo: Decodable { let sha: String }
            let content: ContentInfo
        }
        do {
            let parsed = try JSONDecoder().decode(PutResponse.self, from: data)
            return parsed.content.sha
        } catch {
            throw GitHubSyncError.decodeFailed(error.localizedDescription)
        }
    }

    private func request(url: URL, method: String, token: String) -> URLRequest {
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 25
        req.cachePolicy = .reloadIgnoringLocalCacheData
        req.setValue("Bearer \(token.trimmingCharacters(in: .whitespacesAndNewlines))", forHTTPHeaderField: "Authorization")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        req.setValue("2022-11-28", forHTTPHeaderField: "X-GitHub-Api-Version")
        req.setValue("ImhotepOpenBoard", forHTTPHeaderField: "User-Agent")
        return req
    }

    private func perform(_ request: URLRequest) async throws -> (Data, HTTPURLResponse) {
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else {
                throw GitHubSyncError.badResponse(0, "Invalid HTTP response.")
            }
            return (data, http)
        } catch let error as URLError {
            switch error.code {
            case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed, .cannotFindHost, .cannotConnectToHost, .timedOut:
                throw GitHubSyncError.offline
            default:
                throw error
            }
        }
    }

    private func validateStatus(_ code: Int, data: Data, missingMeansRepoNotFound: Bool) throws {
        guard !(200...299).contains(code) else { return }
        struct APIError: Decodable { let message: String? }
        let message = (try? JSONDecoder().decode(APIError.self, from: data))?.message ?? ""
        switch code {
        case 401: throw GitHubSyncError.unauthorized
        case 403: throw GitHubSyncError.forbidden(message)
        case 404 where missingMeansRepoNotFound: throw GitHubSyncError.repositoryNotFound
        case 409: throw GitHubSyncError.conflict
        default: throw GitHubSyncError.badResponse(code, message)
        }
    }
}
