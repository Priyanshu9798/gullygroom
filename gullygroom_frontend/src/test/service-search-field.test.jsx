import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { ServiceSearchField } from "@/features/public/catalog";

afterEach(cleanup);

it("distinguishes service search and applies only on submit", () => {
  const onSearch = vi.fn();
  render(<ServiceSearchField value="" onSearch={onSearch} />);
  fireEvent.change(screen.getByRole("searchbox", { name: /service names/i }), {
    target: { value: "  Beard %  " },
  });
  expect(onSearch).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: "Apply" }));
  expect(onSearch).toHaveBeenCalledWith("Beard %");
});
