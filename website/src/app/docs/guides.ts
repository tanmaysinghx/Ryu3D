export const guides = [
  {
    slug: "installation",
    label: "Installation",
    title: "Install Ryu3D Studio",
    group: "Getting started",
    intro:
      "Choose your desktop package, launch the Project Hub, and find the workspace where your games will live.",
  },
  {
    slug: "first-project",
    label: "Your first project",
    title: "Create your first scene",
    group: "Getting started",
    intro:
      "Build a two-cube scene called LanternGarden. By the end you’ll have saved it, played it through its camera, and reopened it from disk.",
  },
  {
    slug: "scene-editing",
    label: "Scene editing",
    title: "Work in the scene editor",
    group: "Using Studio",
    intro:
      "Use the viewport to frame a subject, the Hierarchy to select it, and the Inspector to change it precisely.",
  },
  {
    slug: "scripting",
    label: "Java scripting",
    title: "Animate a cube with Java",
    group: "Using Studio",
    intro:
      "Attach a component to the cube from your first scene. The script template already contains a rotation behavior you can tune in the Inspector.",
  },
  {
    slug: "materials",
    label: "Shader materials",
    title: "Make a reusable material",
    group: "Using Studio",
    intro:
      "Give the lantern a colored surface, preview it in the shader graph, and save the material so another shape can use it.",
  },
  {
    slug: "prefabs",
    label: "Assets and prefabs",
    title: "Reuse an entity as a prefab",
    group: "Using Studio",
    intro:
      "Turn an entity and its children into a project asset. Place it again, keep a local variation, and find every scene that uses it.",
  },
] as const;
export type Guide = (typeof guides)[number];
