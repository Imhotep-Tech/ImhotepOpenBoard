// Facts every site version shows. Change them here, not in the pages: each page
// has the same text written in, and this script fills [data-fact] and
// [data-fact-href] elements from it. The Pages workflow sets `version` from
// the latest release on every deploy, so a release needs no edit here.
window.FACTS = {
  name: "ImhotepOpenBoard",
  brand: "Imhotep Tech",
  version: "1.0.0",
  macos: "macOS 15 or later",
  // Measured on the built macOS release DMG: the installed app, the agent command inside it included.
  appSize: "4.4 MB",
  // Idle, a minute after launch with sample data: CPU from process time, memory from `footprint`.
  idleCpu: "0.03%",
  idleRam: "45 MB",
  accounts: "0",
  repo: "https://github.com/Imhotep-Tech/ImhotepOpenBoard",
  issues: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/issues",
  // release.sh attaches a versionless copy alongside the versioned artifacts on every release.
  dmg: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/releases/latest/download/ImhotepOpenBoard.dmg",
  apk: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/releases/latest/download/ImhotepOpenBoard-android-arm64.apk",
  releases: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/releases",
  build: "https://github.com/Imhotep-Tech/ImhotepOpenBoard#build-from-source",
  syncGuide: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/blob/main/SYNC_SETUP.md",
  agentsGuide: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/blob/main/AGENTS.md",
  license: "https://github.com/Imhotep-Tech/ImhotepOpenBoard/blob/main/LICENSE",
  upstream: "https://github.com/igorsyrbu/openboard",
};

(() => {
  const facts = window.FACTS;
  const fill = () => {
    for (const el of document.querySelectorAll("[data-fact]")) {
      const value = facts[el.dataset.fact];
      if (value !== undefined) el.textContent = value;
    }
    for (const el of document.querySelectorAll("[data-fact-href]")) {
      const value = facts[el.dataset.factHref];
      if (value !== undefined) el.setAttribute("href", value);
    }
  };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", fill);
  else fill();
})();
