// Author: Tinashe K
export default defineAppConfig({
  ui: {
    colors: {
      primary: "uzazure",
      secondary: "uzorange",
      success: "green",
      info: "blue",
      warning: "amber",
      error: "red",
      neutral: "slate",
    },
    button: {
      slots: { base: "rounded-lg" },
      defaultVariants: {
        size: "md",
        color: "neutral",
        variant: "outline",
      },
    },
    card: {
      slots: {
        root: "rounded-xl shadow-emhare-panel",
        header: "px-4 py-3 sm:px-4",
        body: "p-4 sm:px-4",
        footer: "px-4 py-3 sm:px-4",
      },
    },
    dashboardPanel: {
      slots: {
        root: "[[data-emhare-workspace]_&]:min-h-0",
        body: "min-h-0 min-w-0 gap-4 p-3 sm:p-4",
      },
    },
    dashboardNavbar: {
      slots: {
        root: "emhare-workspace-masthead h-auto flex-wrap gap-2",
        toggle: "hidden",
        title: "whitespace-normal font-semibold text-emhare-ink",
        right: "min-w-0 max-w-full flex-wrap justify-end",
      },
    },
    dashboardToolbar: {
      slots: { root: "bg-default border-emhare-border" },
    },
    table: {
      slots: { thead: "bg-emhare-canvas", th: "text-emhare-ink" },
    },
    modal: {
      slots: {
        header: "bg-default border-emhare-border py-3",
        body: "bg-emhare-canvas",
        footer: "bg-default py-3",
        title: "text-emhare-ink",
      },
    },
    slideover: {
      slots: {
        header: "emhare-workspace-masthead py-3",
        body: "bg-emhare-canvas",
        footer: "bg-default py-3",
        title: "text-emhare-ink",
      },
    },
    input: {
      slots: { base: "rounded-lg" },
    },
    select: {
      slots: {
        base: "min-h-8 rounded-lg",
      },
    },
    selectMenu: {
      slots: {
        base: "min-h-8 rounded-lg",
      },
    },
  },
});
