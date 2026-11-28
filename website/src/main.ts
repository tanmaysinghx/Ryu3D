import { bootstrapApplication } from "@angular/platform-browser";
import {
  provideRouter,
  withComponentInputBinding,
  withHashLocation,
  withInMemoryScrolling,
  type Routes,
} from "@angular/router";
import { App } from "./app/app";
import { Home } from "./app/home";
import { guides } from "./app/docs/guides";

const routes: Routes = [
  {
    path: "",
    pathMatch: "full",
    component: Home,
    title: "Ryu3D Studio — Open-source Java game engine",
  },
  { path: "docs", pathMatch: "full", redirectTo: "docs/installation" },
  ...guides.map((guide) => ({
    path: "docs/" + guide.slug,
    loadComponent: () =>
      import("./app/docs/docs").then((module) => module.Docs),
    data: { guide },
    title: guide.title + " · Ryu3D Docs",
  })),
  // Keep bookmarks to the original landing-page sections working.
  ...["studio", "features", "top", "main"].map((fragment) => ({
    path: fragment,
    redirectTo: "/#" + fragment,
    pathMatch: "full" as const,
  })),
  {
    path: "docs",
    children: [{ path: "**", redirectTo: "/docs/installation" }],
  },
  { path: "**", redirectTo: "" },
];

bootstrapApplication(App, {
  providers: [
    provideRouter(
      routes,
      withComponentInputBinding(),
      withHashLocation(),
      withInMemoryScrolling({
        anchorScrolling: "enabled",
        scrollPositionRestoration: "enabled",
      }),
    ),
  ],
}).catch((error) => console.error(error));
