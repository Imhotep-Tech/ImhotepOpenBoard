import Foundation
import Security

/// Stores the GitHub PAT and sync encryption passphrase in the macOS Keychain.
/// During test/snapshot runs (`Launch.isTest`), keeps secrets in memory so the user's Keychain is never touched.
enum SyncKeychain {
    enum Account: String, Sendable {
        case githubPAT = "github_pat"
        case passphrase = "sync_passphrase"
    }

    private static let service = "com.imhoteptech.openboard.sync"
    private static var testSecrets: [Account: String] = [:]

    static func read(_ account: Account) -> String? {
        if Launch.isTest {
            return testSecrets[account]
        }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account.rawValue,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    @discardableResult
    static func write(_ value: String, for account: Account) -> Bool {
        if Launch.isTest {
            if value.isEmpty {
                testSecrets.removeValue(forKey: account)
            } else {
                testSecrets[account] = value
            }
            return true
        }
        if value.isEmpty {
            return delete(account)
        }
        let data = Data(value.utf8)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account.rawValue,
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock,
        ]
        let updateStatus = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if updateStatus == errSecSuccess {
            return true
        }
        if updateStatus == errSecItemNotFound {
            var addQuery = query
            addQuery[kSecValueData as String] = data
            addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock
            return SecItemAdd(addQuery as CFDictionary, nil) == errSecSuccess
        }
        return false
    }

    @discardableResult
    static func delete(_ account: Account) -> Bool {
        if Launch.isTest {
            testSecrets.removeValue(forKey: account)
            return true
        }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account.rawValue,
        ]
        let status = SecItemDelete(query as CFDictionary)
        return status == errSecSuccess || status == errSecItemNotFound
    }
}
