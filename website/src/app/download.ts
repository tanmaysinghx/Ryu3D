import { Component, computed, signal } from "@angular/core";
import {
  chooseDownload,
  detectSystem,
  latestRelease,
  type BrowserInfo,
  type Release,
  type System,
} from "./releases";

@Component({
  selector: "ryu-download",
  templateUrl: "./download.html",
})
export class DownloadButton {
  readonly system = signal<System>({});
  readonly release = signal<Release | null>(null);
  readonly failed = signal(false);
  readonly selectedChip = signal("");
  readonly canSelectChip = computed(() => {
    const release = this.release();
    return (
      release && chooseDownload(release, this.system()).kind === "choose-chip"
    );
  });
  readonly result = computed(() => {
    const system = this.system();
    const release = this.release();
    if (!release) return null;
    return chooseDownload(release, {
      ...system,
      arch: this.selectedChip() || system.arch,
    });
  });
  readonly format = {
    Windows: "EXE",
    macOS: "DMG",
    Linux: "Debian / Ubuntu DEB",
  };
  ngOnInit() {
    void this.check();
  }

  async check() {
    const browser: BrowserInfo = navigator;
    this.system.set(detectSystem(browser));
    if (!this.system().os) return;
    this.failed.set(false);
    try {
      const [response, hints] = await Promise.all([
        fetch(latestRelease, { signal: AbortSignal.timeout(8000) }),
        browser.userAgentData
          ?.getHighEntropyValues?.(["architecture", "bitness"])
          .catch(() => ({})),
      ]);
      if (!response.ok) throw new Error("Release unavailable");
      const release: Release = await response.json();
      if (!release.tag_name || !Array.isArray(release.assets))
        throw new Error("Invalid release");
      this.system.set(detectSystem(browser, hints));
      this.release.set(release);
    } catch {
      this.failed.set(true);
    }
  }
}
