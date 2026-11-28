import { Component } from "@angular/core";
import { RouterLink, RouterLinkActive, RouterOutlet } from "@angular/router";
import { repository } from "./releases";

@Component({
  selector: "ryu-site",
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: "./app.html",
})
export class App {
  readonly repo = repository;

  skipToContent(event: MouseEvent, main: HTMLElement) {
    event.preventDefault();
    main.focus();
    main.scrollIntoView();
  }
}
