import { describe, expect, it } from "vitest";
import { cropSquare } from "./picture";

describe("cropSquare", () => {
  it("centres a wide photo", () => expect(cropSquare(400, 200)).toEqual({ size: 200, x: 100, y: 0 }));
  it("keeps the upper part of a tall photo", () => expect(cropSquare(200, 400)).toEqual({ size: 200, x: 0, y: 50 }));
  it("keeps all of a square photo", () => expect(cropSquare(300, 300)).toEqual({ size: 300, x: 0, y: 0 }));
});
