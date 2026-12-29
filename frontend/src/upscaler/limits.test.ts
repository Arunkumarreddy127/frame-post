import { describe, expect, it } from "vitest";
import { availableScales } from "./limits";

describe("availableScales", () => {
  it("drops scales whose output would exceed the limit for the media type", () => {
    expect(availableScales(1024, 768, "video")).toEqual([2, 4]);
    expect(availableScales(1920, 1080, "video")).toEqual([2]);
    expect(availableScales(1080, 1920, "image")).toEqual([2, 4]);
    expect(availableScales(5000, 3000, "image")).toEqual([]);
  });
});
