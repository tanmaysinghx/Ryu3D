# Ryu3D product website

A standalone Angular application for the Ryu3D game engine. The landing page pairs a landscape illustration with a tour of three real Studio workspaces. Each editor capture opens at full resolution.

## Local development

Use Node.js 22.22.3+, 24.15+, or 26.x within the supported major versions. From the repository root:

```sh
cd website
npm ci
npm start
```

Open [localhost:4200](http://localhost:4200). Angular rebuilds the app as you edit.

## Production and checks

Run `npm test` to check desktop platform and processor selection, SDK fallback, and release asset validation. Run `npm run build` to compile the Angular templates and produce the optimized static site in `dist/ryu3d/browser/`. The relative base URL supports deployment at a domain root or a subdirectory.

## GitHub Pages

Changes to `website/` on `main` publish automatically to [Ryu3D on GitHub Pages](https://tanmaysinghx.github.io/Ryu3D/). The **Deploy website to GitHub Pages** workflow tests the app, builds it and deploys the contents of `dist/ryu3d/browser/`. You can also run the workflow manually from the Actions tab.

## Product documentation

Use **Docs** in the main navigation to open the native Angular manual. The installation page is at [localhost:4200/#/docs/installation](http://localhost:4200/#/docs/installation). Each guide has its own bookmarkable URL and works on a static host under a subdirectory. Chapter metadata and article templates live in `src/app/docs/`.

## Downloads

The Angular download component reads the [latest public Ryu3D release](https://api.github.com/repos/tanmaysinghx/Ryu3D/releases/latest). It uses the uploaded asset URL for the visitor's operating system and processor. If the browser hides the processor, visitors can select their chip. macOS can use the Java SDK ZIP when its native installer is unavailable. Mobile devices show desktop availability, and failed release requests show a retry button.

## Artwork

The screenshots in `public/assets/` show the shrine project in the scene editor, shader graph and Java editor. The separate [Shrine Valley cover](public/assets/shrine-valley.webp) was created with built-in ImageGen using this prompt:

> Wide cinematic game concept landscape, a solitary vermilion torii gate on the right third of a rocky cedar ridge overlooking a mist-filled blue alpine valley. Layered angular mountains recede into powder blue, a peach dawn rim lights the rock and gate. Foreground on the left is deep indigo shadow for white website typography. Restrained painterly detail, bold readable silhouettes, widescreen panoramic composition. No text, lettering, UI, watermarks or frames.
