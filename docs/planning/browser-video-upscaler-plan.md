# AI Upscaler Plan (browser GPU and server GPU)

Status: Phase 1 (browser GPU) implemented. Phase 2 (server GPU) is not started.

## Goal

A Create option under **Upscale** that upscales an image or video by 2x or 4x and saves the result to the Library. Processing runs on the user's GPU in the browser, or on the GPU of the hosted VPS.

## Decisions

- **Catalog and route:** `GET /api/generations/catalog` lists provider `browser-upscale` ("Browser GPU Upscaler") under the `upscale` type, with inputs `source`, `model` and `scale`. It is used at `/create/upscale` (and `/pages/:pageId/create/upscale`) by choosing it in the Provider list. RunningHub `seedvr2-video-upscale` stays unchanged and remains the default.
- **Browser engine:** [WebSR](https://github.com/sb2702/websr) (`@websr/websr`, MIT) instead of a hand-written Anime4K port.
- **Models:** "Fast" (`websr/cnn-m`, 125 KB) and "Detailed" (`websr/gan-s`, 17 MB, distilled from Real-ESRGAN, for real-life footage). Weights are fetched from jsDelivr, pinned to WebSR `v0.1.0` and verified by SHA-256.
- **Video:** [mediabunny](https://mediabunny.dev) demuxes, decodes, encodes and muxes with WebCodecs, so MP4Box.js is not needed. Audio is carried over when the browser can write it to MP4.
- **Scale:** 2x is one pass; 4x is two chained 2x passes.
- **Billing:** browser upscaling is free. Server GPU upscaling costs credits.

## Phase 1: browser GPU (done)

- Images (PNG, JPEG, WebP) produce PNG. Videos (MP4, MOV, WebM) produce MP4.
- Output long side is limited to 8192 px for images and 4096 px for videos.
- The result can be downloaded, or saved with `POST /api/generations/upscaled` (also under `/api/pages/{pageId}`). The body is the raw file, not multipart, so the 60 MB multipart limit does not apply to it.
- Saved results are `content_generations` rows with provider `BROWSER`, workflow key `browser-upscale`, and one output in R2. A file chosen from the device is not uploaded as a source.
- The source can also be an existing Library file (`sourceKey` on save). It is referenced, not copied: a `content_inputs` row with `referenced=true`, shown as "Made from". If it is a generated output, `parentGenerationId` and `parentResultKey` are set too, so it shows "Used to make". A result saved outside a page from a page's output is stored in that page.
- The upload limit is 500 MB (`UPSCALE_MAX_UPLOAD_SIZE`). A reverse proxy or CDN in front of the backend may impose a lower limit (Cloudflare's free plan stops at 100 MB).

Not included:

- WebGL2 fallback. Browsers without WebGPU see an "unsupported" message. [`@websr/webgl`](https://github.com/sb2702/websr-webgl) can be added for the "Fast" model if this affects real users.
- Transparency: image output is opaque.

## Phase 2: server GPU (not started)

**Blocker:** confirm the VPS has a usable GPU. Run `nvidia-smi` on it (and `vulkaninfo --summary` for non-NVIDIA cards). Without a GPU, do not run this on CPU; rent a GPU host or keep using RunningHub SeedVR2.

Proposed design:

1. The page gets a "Run on" choice: this device (default when WebGPU works) or Framepost server.
2. The source file is uploaded to R2 under `inputs/`.
3. The backend queues a job in MongoDB (`PROCESSING` generation, provider `SERVER`) and runs one job at a time.
4. A worker runs [`realesrgan-ncnn-vulkan`](https://github.com/xinntao/Real-ESRGAN-ncnn-vulkan) for images. For videos, `ffmpeg` extracts frames, Real-ESRGAN upscales them, and `ffmpeg` re-encodes them with the original audio.
5. The result is stored in R2 and progress is streamed over the existing generation events endpoint.
6. Credits are reserved when the job is queued, charged on success and released on failure, using a cost-catalogue price per megapixel (images) or per megapixel-second (videos).

To decide before building: maximum input resolution and duration, price per unit, and whether the worker runs on the backend host or a separate GPU machine.

## Risks

- **Performance:** 4x costs about five times as much as 2x. Long or high-resolution videos may be slow or exhaust GPU memory.
- **Browser support:** Chrome and Edge on desktop are the most reliable for WebGPU and WebCodecs.
- **Memory:** the output video is built in browser memory before download or save.
- **Third-party weights:** if jsDelivr is unreachable, the models cannot load.
