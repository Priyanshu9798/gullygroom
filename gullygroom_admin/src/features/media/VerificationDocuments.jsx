import { useState } from "react";

import { request } from "@/lib/api/client";

const categories = [
  "BUSINESS_REGISTRATION",
  "SHOP_LICENCE",
  "OWNER_IDENTITY",
  "ADDRESS_PROOF",
  "OTHER",
];

export default function VerificationDocuments({ shop, reviewer = false }) {
  const root = `/${reviewer ? "admin" : "owner"}/shops/${shop}/documents`;

  const [rows, setRows] = useState(null);

  const [busy, setBusy] = useState(false);

  const [message, setMessage] = useState("");

  const [replace, setReplace] = useState(null);

  async function run(action) {
    setBusy(true);

    setMessage("");

    try {
      if (action) await action();

      setRows(await request(root, { cache: "no-store" }));

      setReplace(null);
    } catch (err) {
      setRows(null);

      setMessage(
        err.status === 403
          ? "Document access denied."
          : "Document request failed. Refresh before retrying.",
      );
    } finally {
      setBusy(false);
    }
  }

  function submit(event) {
    event.preventDefault();

    const form = event.currentTarget;

    const file = form.elements.file.files[0];

    if (
      !file ||
      !["image/jpeg", "image/png", "application/pdf"].includes(file.type) ||
      file.size > 5000000 ||
      !file.size
    ) {
      setMessage("Choose a JPEG, PNG or PDF up to 5 MB.");

      return;
    }

    const query = new URLSearchParams({
      category: replace?.category ?? form.elements.category.value,
    });

    if (replace) query.set("replace", replace.id);

    run(async () => {
      await request(root + "?" + query, {
        method: "POST",
        headers: { "Content-Type": file.type },
        body: file,
        retry: false,
      });

      form.reset();
    });
  }

  async function download(row) {
    const blob = await request(root + "/" + row.id, { blob: true, cache: "no-store" });

    const link = document.createElement("a");

    link.download =
      "verification." +
      ({ "image/png": "png", "image/jpeg": "jpg", "application/pdf": "pdf" }[blob.type] ?? "bin");

    link.href = URL.createObjectURL(blob);

    try {
      link.click();
    } finally {
      setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    }
  }

  return (
    <section className="my-4 space-y-3">
      <button type="button" className="font-semibold" disabled={busy} onClick={() => run()}>
        {rows ? "Refresh private documents" : "View private verification documents"}
      </button>

      {message && <p role="alert">{message}</p>}

      {busy && <p role="status">Processing document request…</p>}

      {rows && (
        <fieldset disabled={busy} className="space-y-3 min-w-0">
          {!rows.length && <p>No documents available.</p>}

          {rows.map((row) => (
            <div className="flex flex-wrap gap-3" key={row.id}>
              <span>
                {row.category.replaceAll("_", " ")} · {row.verification_status} · Scan{" "}
                {row.scan_state}
              </span>

              {row.scan_state === "CLEAN" && (
                <button type="button" onClick={() => run(() => download(row))}>
                  Download
                </button>
              )}

              {reviewer &&
                row.verification_status === "PENDING" &&
                ["APPROVED", "REJECTED"].map((decision) => (
                  <button
                    key={decision}
                    type="button"
                    onClick={() =>
                      run(() =>
                        request(root + "/" + row.id + "/decision?decision=" + decision, {
                          method: "POST",
                        }),
                      )
                    }
                  >
                    {decision === "APPROVED" ? "Approve document" : "Reject document"}
                  </button>
                ))}

              {!reviewer && (
                <>
                  <button type="button" onClick={() => setReplace(row)}>
                    Replace
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      if (window.confirm("Revoke access to this document?"))
                        run(() => request(root + "/" + row.id, { method: "DELETE" }));
                    }}
                  >
                    Revoke
                  </button>
                </>
              )}
            </div>
          ))}

          {!reviewer && (
            <form onSubmit={submit} className="grid gap-3">
              <p>
                Aadhaar is optional. Submit only requested evidence. Files stay quarantined until
                scanning succeeds.
              </p>

              {replace ? (
                <button type="button" onClick={() => setReplace(null)}>
                  Cancel replacement of {replace.category}
                </button>
              ) : (
                <select aria-label="Document category" name="category">
                  {categories.map((c) => (
                    <option key={c} value={c}>
                      {c.replaceAll("_", " ")}
                    </option>
                  ))}
                </select>
              )}

              <input
                name="file"
                type="file"
                aria-label="Verification document"
                accept="image/jpeg,image/png,application/pdf"
                required
              />

              <button type="submit">{replace ? "Submit replacement" : "Submit document"}</button>
            </form>
          )}
        </fieldset>
      )}
    </section>
  );
}
