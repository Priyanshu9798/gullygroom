import { it, expect, vi, afterEach } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { request } from "@/lib/api/client";
import { upload, validateFile } from "@/features/media/upload";
import OptimizedImage from "@/features/media/OptimizedImage";
vi.mock("@/lib/api/client", () => ({ request: vi.fn() }));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.resetAllMocks();
});
it("rejects SVG, disguised, oversized and huge pixel files before preview", async () => {
  const limits = { maxBytes: 100, maxEdge: 6000, maxPixels: 20000000 };
  const bytes = new Uint8Array(24);
  const file = {
    size: 24,
    type: "image/png",
    slice: () => ({ arrayBuffer: async () => bytes.buffer }),
  };
  await expect(validateFile({ ...file, size: 101 }, limits)).rejects.toThrow(/MiB/);
  await expect(validateFile({ ...file, type: "image/svg+xml" }, limits)).rejects.toThrow(/SVG/);
  await expect(validateFile(file, limits)).rejects.toThrow(/content/);
  bytes.set([137, 80, 78, 71, 13, 10, 26, 10]);
  const data = new DataView(bytes.buffer);
  data.setUint32(16, 5000);
  data.setUint32(20, 5000);
  await expect(validateFile(file, limits)).rejects.toThrow(/dimensions/);
  data.setUint32(20, 300);
  expect(await validateFile(file, limits)).toBe("png");
});
it("reserves layout and falls back on delivery failure", () => {
  const props = { alt: "Cover", sources: { 320: "small", 640: "large" } };
  const { rerender } = render(<OptimizedImage {...props} />);
  const img = screen.getByAltText("Cover");
  expect(img.getAttribute("loading")).toBe("lazy");
  expect(img.getAttribute("srcset")).toContain("large 640w");
  expect(img.width).toBe(640);
  rerender(<OptimizedImage {...props} priority />);
  expect(img.getAttribute("loading")).toBe("eager");
  fireEvent.error(img);
  expect(screen.getByRole("img", { name: "Cover unavailable" })).toBeTruthy();
});
it("cancels, retries after network failure and finalizes only the successful grant", async () => {
  const control = new AbortController();
  const progress = vi.fn();
  let n = 0;
  request.mockImplementation(async (path) =>
    path === "/media"
      ? { id: ++n, upload: { endpoint: "https://uploads.invalid", fields: {} } }
      : null,
  );
  vi.stubGlobal(
    "XMLHttpRequest",
    class {
      upload = {};
      open() {}
      abort() {
        this.onabort();
      }
      send() {
        if (n === 1) control.abort();
        else if (n === 2) this.onerror();
        else {
          this.upload.onprogress({ lengthComputable: true, loaded: 5, total: 10 });
          this.status = 201;
          this.onload();
        }
        this.onloadend();
      }
    },
  );
  const send = (signal) =>
    upload(
      new File(["data"], "pic.png"),
      "png",
      { kind: "COVER", shop: 1, target: 1 },
      "original",
      progress,
      signal,
    );
  await expect(send(control.signal)).rejects.toThrow(/cancelled/);
  await expect(send(new AbortController().signal)).rejects.toThrow(/Retry/);
  await send(new AbortController().signal);
  expect(progress).toHaveBeenCalledWith(50);
  expect(request.mock.calls.map(([path, opts]) => opts.method + " " + path)).toEqual([
    "POST /media",
    "DELETE /media/1",
    "POST /media",
    "DELETE /media/2",
    "POST /media",
    "POST /media/3/finish",
  ]);
});
