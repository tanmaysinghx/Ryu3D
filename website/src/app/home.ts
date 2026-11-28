import { Component, signal } from "@angular/core";
import { DownloadButton } from "./download";

@Component({
  selector: "ryu-home",
  imports: [DownloadButton],
  templateUrl: "./home.html",
  styleUrl: "./home.css",
})
export class Home {
  readonly outline = signal(false);
  readonly outlineLoaded = signal(false);

  showOutline() {
    this.outlineLoaded.set(true);
    this.outline.set(true);
  }

  readonly tools = [
    {
      name: "Scene editor",
      icon: "cube",
      image: "scene",
      title: "Compose a world",
      description:
        "Arrange entities in 2D or 3D, adjust their components in the Inspector, and reuse assemblies as linked prefabs.",
      alt: "A shrine assembled from trees, lanterns and a torii gate in the Ryu3D scene editor.",
    },
    {
      name: "Shader graph",
      icon: "nodes",
      image: "shader",
      title: "Shape a material",
      description:
        "Wire BSDF inputs to the material output and inspect the result on a live sphere preview as you work.",
      alt: "The Studio shader graph with a Principled BSDF connected to Material Output alongside a 3D preview.",
    },
    {
      name: "Java editor",
      icon: "code",
      image: "code",
      title: "Script the behavior",
      description:
        "Write a component next to the scene it controls. Compile from the toolbar and follow diagnostics back to their source.",
      alt: "Lantern.java open in the Studio code editor with the shrine scene hierarchy alongside it.",
    },
  ];
  readonly view = signal(this.tools[0]);
}
