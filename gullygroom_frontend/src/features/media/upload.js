import { request } from "@/lib/api/client";

export async function validateFile(file, limits) {
  if (!file?.size || file.size > limits.maxBytes)
    throw Error(
      "Choose a nonempty image up to " + (limits.maxBytes / 1048576).toFixed(1) + " MiB.",
    );
  const format = { "image/jpeg": "jpg", "image/png": "png", "image/webp": "webp" }[file.type];
  if (!format) throw Error("Choose JPEG, PNG or WebP. SVG is unsupported.");
  const bytes = new Uint8Array(await file.slice(0, 262144).arrayBuffer());
  const chars = String.fromCharCode(...bytes.subarray(0, 12));
  const valid = {
    jpg: bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255,
    png: chars.startsWith("\x89PNG\r\n\x1a\n"),
    webp: chars.startsWith("RIFF") && chars.slice(8) === "WEBP",
  };
  if (!valid[format]) throw Error("The file content does not match its image type.");
  const [width, height] = dimensions(bytes, format);
  if (
    !width ||
    !height ||
    width > limits.maxEdge ||
    height > limits.maxEdge ||
    width * height > limits.maxPixels
  )
    throw Error("Image dimensions are invalid or exceed the upload limit.");
  return format;
}

function direct(ticket, file, progress, signal) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    const abort = () => xhr.abort();
    signal.throwIfAborted();
    const form = new FormData();
    for (const [key, value] of Object.entries(ticket.upload.fields)) form.append(key, value);
    form.append("file", file);
    xhr.open("POST", ticket.upload.endpoint);
    xhr.timeout = 90000;
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) progress(Math.round((e.loaded * 100) / e.total));
    };
    xhr.onload = () =>
      xhr.status >= 200 && xhr.status < 300
        ? resolve()
        : reject(Error("Upload rejected. Check the file and try again."));
    xhr.onerror = xhr.ontimeout = () =>
      reject(Error("Photo storage unavailable. Retry this upload."));
    xhr.onabort = () => reject(Error("Upload cancelled."));
    xhr.onloadend = () => signal.removeEventListener("abort", abort);
    signal.addEventListener("abort", abort, { once: true });
    xhr.send(form);
  });
}

export async function upload(file, format, target, replace, progress, signal) {
  const ticket = await request("/media", {
    method: "POST",
    retry: false,
    signal,
    body: JSON.stringify({ ...target, replace, bytes: file.size, format }),
  });
  const path = "/media/" + ticket.id;
  let submitted = false;
  try {
    await direct(ticket, file, progress, signal);
    signal.throwIfAborted();
    submitted = true;
    return await request(path + "/finish", { method: "POST", body: "{}", signal });
  } catch (error) {
    // After submission a lost response could hide a committed replacement.
    if (!submitted)
      await request(path, { method: "DELETE" }).catch(() => {
        /* pending cleanup has a durable deadline */
      });
    throw error;
  }
}

// Bound preview work before handing the file to the browser decoder.
// The provider and backend independently enforce the actual attachment limits.
function dimensions(bytes, format) {
  const view = new DataView(bytes.buffer);
  if (bytes.length < 24) return [];
  if (format === "png") return [view.getUint32(16), view.getUint32(20)];
  if (format === "webp" && bytes.length >= 30) {
    const packed = view.getUint32(21, true);
    switch (bytes[15]) {
      case 88:
        return [1 + (view.getUint32(24, true) & 0xffffff), 1 + (view.getUint32(26, true) >>> 8)];
      case 76:
        return [1 + (packed & 16383), 1 + ((packed >>> 14) & 16383)];
      case 32:
        return [view.getUint16(26, true) & 16383, view.getUint16(28, true) & 16383];
    }
  }
  if (format === "jpg") {
    for (let pos = 2; pos + 9 <= bytes.length && bytes[pos] === 255;) {
      const marker = bytes[pos + 1];
      if (marker === 255) {
        pos++;
        continue;
      }
      if ([192, 193, 194, 195, 197, 198, 199, 201, 202, 203, 205, 206, 207].includes(marker))
        return [view.getUint16(pos + 7), view.getUint16(pos + 5)];
      if (marker === 218 || marker === 217) break;
      pos += 2 + view.getUint16(pos + 2);
    }
  }
  return [];
}
