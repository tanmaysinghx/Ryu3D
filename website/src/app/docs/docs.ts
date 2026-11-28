import { Component, computed, inject, input } from "@angular/core";
import { Router, RouterLink } from "@angular/router";
import { DownloadButton } from "../download";
import { guides, type Guide } from "./guides";

@Component({
  selector: "ryu-docs",
  imports: [RouterLink, DownloadButton],
  templateUrl: "./docs.html",
  styleUrl: "./docs.css",
})
export class Docs {
  private readonly router = inject(Router);

  openGuide(slug: string) {
    void this.router.navigate(["/docs", slug]);
  }

  readonly guide = input.required<Guide>();
  readonly groups = ["Getting started", "Using Studio"];
  readonly guides = guides;
  readonly index = computed(() =>
    guides.findIndex((page) => page.slug === this.guide().slug),
  );
  readonly previous = computed(() => guides[this.index() - 1]);
  readonly next = computed(() => guides[this.index() + 1]);
}
