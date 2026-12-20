import { Button } from "@/components/ui/button";
import { useWrite } from "./api";
import { toast } from "sonner";

export function Load({ query, children }) {
  if (query.isPending)
    return (
      <div role="status" className="skeleton-card">
        Loading...
      </div>
    );
  if (query.error)
    return (
      <div role="alert" className="notice-box">
        {[401, 403].includes(query.error.status)
          ? "Sign in with an authorized account to continue."
          : query.error.status >= 500 || query.error.code === "NETWORK_ERROR"
            ? "The salon service is unavailable."
            : query.error.message}{" "}
        <Button onClick={() => query.refetch()}>Retry</Button>
      </div>
    );
  if (query.data == null)
    return (
      <p role="status">
        No data returned. <Button onClick={() => query.refetch()}>Retry</Button>
      </p>
    );
  return children(query.data);
}
export function Action({ path, body, method = "POST", children, confirm, done }) {
  const { send, pending } = useWrite();
  return (
    <Button
      type="button"
      size="sm"
      variant="outline"
      disabled={pending}
      onClick={() => {
        if (!confirm || window.confirm(confirm)) void send(path, body, method, done);
      }}
    >
      {children}
    </Button>
  );
}
export function Form({
  path,
  method = "POST",
  build,
  children,
  label = "Save",
  done,
  disabled,
  confirm,
}) {
  const { send, pending } = useWrite();
  return (
    <form
      className="space-y-3"
      onChange={path.endsWith("/eligibility") ? () => done?.(undefined) : undefined}
      onSubmit={(e) => {
        e.preventDefault();
        const form = e.currentTarget;
        if (confirm && !window.confirm(confirm)) return;
        try {
          const data = new FormData(form);
          const body = build ? build(Object.fromEntries(data), data) : Object.fromEntries(data);
          void send(path, body, method, (result) => {
            if (!path.endsWith("/eligibility")) form.reset();
            done?.(result);
          });
        } catch (error) {
          toast.error(error.message);
        }
      }}
    >
      <fieldset className="grid gap-3 sm:grid-cols-2 min-w-0" disabled={pending}>
        {children}
      </fieldset>
      <Button disabled={disabled || pending}>{pending ? "Saving..." : label}</Button>
    </form>
  );
}
export function Field({ name, label, options, value, type = "text", optional, ...props }) {
  return (
    <label className="grid gap-1 text-sm font-medium min-w-0">
      {label}
      {options ? (
        <select
          className="form-input w-full"
          name={name}
          required={!optional}
          defaultValue={value ?? ""}
          {...props}
        >
          {options.map((item) =>
            Array.isArray(item) ? (
              <option key={item[0]} value={item[0]}>
                {item[1]}
              </option>
            ) : (
              <option key={item}>{item}</option>
            ),
          )}
        </select>
      ) : (
        <input
          className="form-input w-full"
          type={type}
          name={name}
          required={!optional}
          defaultValue={value ?? ""}
          {...props}
        />
      )}
    </label>
  );
}
export function Card({ title, children }) {
  return (
    <section className="min-w-0 space-y-3 p-4 sm:p-5 border rounded-xl bg-card shadow-sm break-words">
      {title && <h2 className="data-title">{title}</h2>}
      {children}
    </section>
  );
}
export function Toggle({ name, value, children }) {
  return (
    <label className="flex items-center gap-2 text-sm">
      <input type="checkbox" name={name} defaultChecked={value} className="accent-orange-500" />
      {children}
    </label>
  );
}
