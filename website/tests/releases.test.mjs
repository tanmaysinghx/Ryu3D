import test from "node:test";
import assert from "node:assert/strict";
import {
  detectSystem,
  chooseDownload,
  repository,
} from "../src/app/releases.ts";

const tag = "v1.2.3";
const names = [
  "Ryu3D-1.2.3-Windows-x64.exe",
  "Ryu3D-1.2.3-Linux-x64.deb",
  "Ryu3D-1.2.3-macOS-arm64.dmg",
  "ryu3d-1.2.3-sdk.zip",
  "ryu3d-1.2.3-sources.jar",
];
const release = {
  tag_name: tag,
  assets: names.map((name) => ({
    name,
    state: "uploaded",
    browser_download_url: repository + "/releases/download/" + tag + "/" + name,
  })),
};

test("desktop browsers get the matching uploaded asset", () => {
  for (const [platform, ua, hints, expected] of [
    ["Win32", "Windows NT 10.0; Win64; x64", {}, names[0]],
    ["Linux x86_64", "Firefox", {}, names[1]],
    [
      "MacIntel",
      "Macintosh; Intel Mac OS X",
      { architecture: "arm", bitness: "64" },
      names[2],
    ],
    [
      "MacIntel",
      "Macintosh; Intel Mac OS X",
      { architecture: "x86", bitness: "64" },
      names[3],
    ],
  ]) {
    const system = detectSystem({ platform, userAgent: ua }, hints);
    assert.equal(
      chooseDownload(release, system).url,
      repository + "/releases/download/" + tag + "/" + expected,
    );
  }
});

test("mobile, iPad desktop mode, ChromeOS and unknown systems get no download", () => {
  for (const nav of [
    { platform: "MacIntel", maxTouchPoints: 5 },
    { userAgent: "Linux; Android 13" },
    { userAgent: "iPhone" },
    { userAgent: "X11; CrOS x86_64" },
    {},
  ]) {
    assert.equal(chooseDownload(release, detectSystem(nav)).kind, "desktop");
  }
});

test("hidden or unsupported CPU information cannot silently choose another architecture", () => {
  assert.equal(
    chooseDownload(
      release,
      detectSystem({ platform: "MacIntel", userAgent: "Intel Mac OS X" }),
    ).kind,
    "choose-chip",
  );
  assert.equal(
    chooseDownload(release, detectSystem({ platform: "Linux aarch64" })).kind,
    "unavailable",
  );
  assert.equal(
    chooseDownload(
      release,
      detectSystem(
        { platform: "Win32" },
        { architecture: "x86", bitness: "32" },
      ),
    ).kind,
    "unavailable",
  );
});

test("SDK fallback is Mac-specific and uses an uploaded asset", () => {
  const sdkOnly = { ...release, assets: release.assets.slice(3) };
  assert.equal(chooseDownload(sdkOnly, { os: "macOS" }).kind, "sdk");
  assert.equal(chooseDownload(sdkOnly, { os: "Windows" }).kind, "unavailable");
  assert.equal(
    chooseDownload({ ...release, assets: [] }, { os: "macOS" }).kind,
    "unavailable",
  );
});

test("reject drafts, prereleases, incomplete uploads and unrelated URLs", () => {
  const asset = release.assets[0];
  for (const r of [
    { ...release, draft: true },
    { ...release, prerelease: true },
    { ...release, assets: [{ ...asset, state: "new" }] },
    {
      ...release,
      assets: [
        { ...asset, browser_download_url: "https://example.org/file.exe" },
      ],
    },
  ]) {
    assert.equal(
      chooseDownload(r, { os: "Windows", arch: "x64" }).kind,
      "unavailable",
    );
  }
});
