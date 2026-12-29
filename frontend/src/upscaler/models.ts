import WebSR, { type NetworkName } from "@websr/websr";

export type UpscaleModel = "fast" | "detailed";

const WEIGHTS_URL =
  "https://cdn.jsdelivr.net/gh/sb2702/websr@v0.1.0/weights/websr";

export const UPSCALE_MODELS: Record<
  UpscaleModel,
  { label: string; network: NetworkName; url: string; sha256: string }
> = {
  fast: {
    label: "Fast",
    network: "websr/cnn-m",
    url: `${WEIGHTS_URL}/cnn-m.bin`,
    sha256: "f5d1c334dd486640c562fc6390cb89a6258f1c057d58fd8d56c36d18ac1c3cf1",
  },
  detailed: {
    label: "Detailed (17 MB download)",
    network: "websr/gan-s",
    url: `${WEIGHTS_URL}/gan-s.bin`,
    sha256: "94982de53a6e958fa85922ff68e63c47e57a40d9ebf383abaeb1740d4a7090f1",
  },
};

export async function loadWeights(model: UpscaleModel) {
  const { url, sha256 } = UPSCALE_MODELS[model];
  const response = await fetch(url);
  if (!response.ok) throw new Error("Unable to download the upscaling model");
  const buffer = await response.arrayBuffer();
  const digest = await crypto.subtle.digest("SHA-256", buffer);
  const hex = Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, "0"),
  ).join("");
  if (hex !== sha256) {
    throw new Error("The downloaded upscaling model failed its integrity check");
  }
  return WebSR.parseBinaryWeights(buffer);
}
