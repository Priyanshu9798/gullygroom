import { it, expect, vi, afterEach } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { request } from "@/lib/api/client";
import { upload, validateFile } from "@/features/media/upload";
import VerificationDocuments from "@/features/media/VerificationDocuments";
import { Photo } from "@/components/shared/ui";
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
  request.mockImplementation(async (path, options) => {
    if (path === "/media") return { id: ++n };
    expect(options.body).toBeInstanceOf(File);
    expect(options.headers["Content-Type"]).toBe("application/octet-stream");
    if (n === 1) {
      control.abort();
      throw Error("cancelled");
    }
    if (n === 2) throw Error("Retry");
    options.uploadProgress(50);
  });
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
    "POST /media/1/finish",
    "POST /media",
    "POST /media/2/finish",
    "POST /media",
    "POST /media/3/finish",
  ]);
});

it("tries an independently signed JPEG once and resets on asset replacement", () => {
  const onError = vi.fn();
  const jpeg =
    "https://res.cloudinary.com/example/image/authenticated/s--a--/c_limit,f_jpg,w_320/v1/photo";
  const webp =
    "https://res.cloudinary.com/example/image/authenticated/s--b--/c_limit,f_webp,w_640/v1/photo";
  const props = { sources: { 320: jpeg, 640: webp }, alt: "Salon", onError };
  const { rerender } = render(<OptimizedImage {...props} />);
  const initial = screen.getByAltText("Salon");
  Object.defineProperty(initial, "currentSrc", { value: webp });
  fireEvent.error(initial);
  const retry = screen.getByAltText("Salon");
  expect(retry.src).toBe(jpeg);
  expect(retry.hasAttribute("srcset")).toBe(false);
  expect(onError).not.toHaveBeenCalled();
  fireEvent.error(retry);
  expect(onError).toHaveBeenCalledTimes(1);
  expect(screen.getByRole("img", { name: "Salon unavailable" })).toBeTruthy();
  rerender(<OptimizedImage {...props} sources={{ 320: jpeg, 640: webp + "2" }} />);
  fireEvent.error(screen.getByAltText("Salon"));
  expect(onError).toHaveBeenCalledTimes(2);
  expect(screen.queryByAltText("Salon")).toBeNull();
});

it("uses opaque signed fallbacks once and ignores stale failures", () => {
  const delivery = { version: 1, webp: { 60: "/opaque-a" }, jpeg: "/opaque-b" };
  const { rerender } = render(<OptimizedImage delivery={delivery} alt="Tiny" />);
  const first = screen.getByAltText("Tiny");
  expect(first.getAttribute("srcset")).toBe("/opaque-a 60w");
  fireEvent.error(first);
  const retry = screen.getByAltText("Tiny");
  expect(retry.getAttribute("src")).toBe("/opaque-b");
  rerender(<OptimizedImage delivery={{ ...delivery, webp: { 60: "/fresh" } }} alt="Tiny" />);
  fireEvent.error(retry);
  expect(screen.getByAltText("Tiny").getAttribute("src")).toBe("/fresh");
  rerender(<OptimizedImage delivery={{ jpeg: "/only" }} alt="Tiny" />);
  fireEvent.error(screen.getByAltText("Tiny"));
  expect(screen.queryByAltText("Tiny")).toBeNull();
});

it("keeps quarantined verification data outside the photo workflow", async () => {
  request.mockResolvedValue([
    { id: "doc", category: "OTHER", verification_status: "QUARANTINE", scan_state: "UNAVAILABLE" },
  ]);
  render(<VerificationDocuments shop={7} />);
  fireEvent.click(screen.getByText("View private verification documents"));
  await screen.findByText(/Scan UNAVAILABLE/);
  expect(request).toHaveBeenCalledWith("/owner/shops/7/documents", { cache: "no-store" });
  expect(screen.queryByText("Download")).toBeNull();
  expect(screen.queryByText("Approve document")).toBeNull();
});

it("resets the shared card when only a signed fallback changes", () => {
  const card = (jpeg) => <Photo shop={{ name: "New", cover: { 320: jpeg, 640: "/same" } }} />;
  const { rerender } = render(card("/old,f_jpg,signed"));
  fireEvent.error(screen.getByRole("img"));
  fireEvent.error(screen.getByRole("img"));
  expect(screen.getByLabelText("New photo placeholder")).toBeTruthy();
  rerender(card("/new,f_jpg,signed"));
  fireEvent.error(screen.getByRole("img"));
  expect(screen.getByRole("img").getAttribute("src")).toBe("/new,f_jpg,signed");
});

it("preserves the upload correlation header even when the error body is empty", async () => {
  const client = await vi.importActual("@/lib/api/client");
  vi.stubGlobal(
    "fetch",
    vi.fn(async () => Response.json({ token: "fixture", headerName: "X-XSRF-TOKEN" })),
  );
  vi.stubGlobal(
    "XMLHttpRequest",
    class {
      upload = {};
      status = 422;
      responseText = "";
      open() {}
      setRequestHeader() {}
      getResponseHeader(name) {
        return (
          { "x-correlation-id": "diagnostic-42", "retry-after": "5" }[name.toLowerCase()] ?? null
        );
      }
      send() {
        this.onload();
        this.onloadend();
      }
    },
  );
  await expect(
    client.request("/media/mock/finish", {
      method: "POST",
      body: new Blob(["fixture"]),
      uploadProgress: vi.fn(),
      retry: false,
    }),
  ).rejects.toMatchObject({ status: 422, correlationId: "diagnostic-42", retryAfter: "5" });
});
