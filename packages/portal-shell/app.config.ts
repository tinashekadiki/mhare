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
    dashboardNavbar: {
      slots: {
        root: "bg-default border-emhare-border",
        title: "text-emhare-ink",
      },
    },
    dashboardToolbar: {
      slots: { root: "bg-default border-emhare-border" },
    },
    table: {
      slots: { thead: "bg-emhare-canvas", th: "text-emhare-ink" },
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
