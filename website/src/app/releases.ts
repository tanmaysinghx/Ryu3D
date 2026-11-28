export const repository = "https://github.com/tanmaysinghx/Ryu3D";
export const latestRelease =
  "https://api.github.com/repos/tanmaysinghx/Ryu3D/releases/latest";

export type Platform = "Windows" | "Linux" | "macOS";
export interface System {
  os?: Platform;
  arch?: string;
}
interface Hints {
  architecture?: string;
  bitness?: string;
}
export interface BrowserInfo {
  userAgent?: string;
  platform?: string;
  maxTouchPoints?: number;
  userAgentData?: {
    platform?: string;
    mobile?: boolean;
    getHighEntropyValues?(keys: string[]): Promise<Hints>;
  };
}
export interface Release {
  tag_name: string;
  draft: boolean;
  prerelease: boolean;
  assets: { name: string; state: string; browser_download_url: string }[];
}
export type Download =
  | { kind: "native"; arch: string; url: string }
  | { kind: "sdk"; url: string }
  | { kind: "choose-chip" | "unavailable" | "desktop" };

export function detectSystem(nav: BrowserInfo, hints: Hints = {}): System {
  const ua = nav.userAgent || "";
  const platform = nav.userAgentData?.platform || nav.platform || "";
  const device = platform + " " + ua;
  if (
    nav.userAgentData?.mobile ||
    /Android|iPad|iPhone|iPod|CrOS|Windows Phone|Mobile/i.test(device) ||
    (/Mac/i.test(platform) && (nav.maxTouchPoints ?? 0) > 1)
  )
    return {};
  let os: Platform;
  if (/Windows|Win32|Win64/i.test(device)) os = "Windows";
  else if (/macOS|Macintosh|MacIntel|Mac OS X/i.test(device)) os = "macOS";
  else if (/Linux/i.test(device)) os = "Linux";
  else return {};

  // Intel Mac user-agent strings are also sent by Apple silicon browsers.
  let arch;
  if (hints.bitness === "32") arch = "32-bit";
  else if (/arm|aarch/i.test(hints.architecture || "")) arch = "arm64";
  else if (hints.architecture === "x86" && hints.bitness === "64") arch = "x64";
  else if (/aarch64|arm64/i.test(device)) arch = "arm64";
  else if (/armv[6-8]l|i[3-6]86/i.test(device)) arch = "32-bit";
  else if (os !== "macOS" && /WOW64|Win64|x86_64|x64|amd64/i.test(device))
    arch = "x64";
  else if (os === "Linux" && /riscv|ppc|s390|mips/i.test(device))
    arch = "other";
  return { os, arch };
}

const extensions = { macOS: "dmg", Windows: "exe", Linux: "deb" };

export function chooseDownload(
  release: Release,
  { os, arch }: System,
): Download {
  if (!os || !extensions[os]) return { kind: "desktop" };
  if (
    !/^v\d+\.\d+\.\d+$/.test(release.tag_name) ||
    release.draft ||
    release.prerelease ||
    !Array.isArray(release.assets)
  )
    return { kind: "unavailable" };
  const version = release.tag_name.slice(1);
  const assets = new Map<string, string>();
  for (const item of release.assets) {
    const expected =
      repository + "/releases/download/" + release.tag_name + "/" + item.name;
    if (item.state === "uploaded" && item.browser_download_url === expected)
      assets.set(item.name, expected);
  }
  const file = (chip: string) =>
    "Ryu3D-" + version + "-" + os + "-" + chip + "." + extensions[os];
  const native = (chip: string): Download => ({
    kind: "native",
    arch: chip,
    url: assets.get(file(chip))!,
  });
  if (assets.has(file("universal"))) return native("universal");
  if (arch && assets.has(file(arch))) return native(arch);
  if (!arch && ["arm64", "x64"].some((chip) => assets.has(file(chip))))
    return { kind: "choose-chip" };
  const sdk = assets.get("ryu3d-" + version + "-sdk.zip");
  if (os === "macOS" && sdk && (!arch || arch === "arm64" || arch === "x64"))
    return { kind: "sdk", url: sdk };
  return { kind: "unavailable" };
}
