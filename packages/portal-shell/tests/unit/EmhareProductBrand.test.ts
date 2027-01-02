// Author: Tinashe K

import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";
import EmhareProductBrand from "../../components/brand/EmhareProductBrand.vue";

describe("EmhareProductBrand", () => {
  it("pairs the portal wordmark with the UZ crest without a subtitle", () => {
    const wrapper = mount(EmhareProductBrand, { props: { appearance: "portal" } });
    expect(
      wrapper.findAll("img").map((image) => [image.attributes("src"), image.attributes("alt")]),
    ).toEqual([
      ["/images/brand/emhare-wordmark-blue-gold.png", "eMhare"],
      ["/images/brand/university-of-zimbabwe-logo.png", "University of Zimbabwe"],
    ]);
    expect(wrapper.text()).toBe("");
  });

  it("uses the compact emblem with app context in operational headers", async () => {
    const wrapper = mount(EmhareProductBrand, {
      props: {
        label: "eMhare Student",
        description: "Academic self-service",
      },
    });

    expect(wrapper.get("img").attributes("src")).toBe("/images/brand/emhare-emblem-blue.png");
    expect(wrapper.get("img").attributes("alt")).toBe("");
    expect(wrapper.text()).toContain("eMhare Student");
    expect(wrapper.text()).toContain("Academic self-service");

    await wrapper.setProps({ showCopy: false });
    expect(wrapper.get("img").attributes("alt")).toBe("eMhare Student");
    expect(wrapper.text()).not.toContain("Academic self-service");
  });

  it("selects the full blue-gold and light wordmarks for secondary powered-by treatment", async () => {
    const wrapper = mount(EmhareProductBrand, {
      props: {
        appearance: "wordmark",
        tone: "blue-gold",
        poweredBy: true,
      },
    });

    expect(wrapper.text()).toContain("Powered by");
    expect(wrapper.get("img").attributes("src")).toBe(
      "/images/brand/emhare-wordmark-blue-gold.png",
    );
    expect(wrapper.get("img").attributes("alt")).toBe("eMhare University Information System");

    await wrapper.setProps({ tone: "light" });
    expect(wrapper.get("img").attributes("src")).toBe("/images/brand/emhare-wordmark-light.png");

    await wrapper.setProps({ tone: "blue", poweredBy: false });
    expect(wrapper.text()).not.toContain("Powered by");
    expect(wrapper.get("img").attributes("src")).toBe("/images/brand/emhare-wordmark-blue.png");
  });
});
