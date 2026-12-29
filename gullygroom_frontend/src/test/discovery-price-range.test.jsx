import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { PriceRangeField } from "@/features/public/catalog";

afterEach(cleanup);

it("applies exact inclusive paise bounds and resets", () => {
  const onApply = vi.fn();
  render(<PriceRangeField onApply={onApply} />);
  fireEvent.change(screen.getByLabelText(/minimum price/i), { target: { value: "5.25" } });
  fireEvent.change(screen.getByLabelText(/maximum price/i), { target: { value: "8" } });
  fireEvent.click(screen.getByRole("button", { name: "Apply price" }));
  expect(onApply).toHaveBeenCalledWith(525, 800);
  fireEvent.change(screen.getByLabelText(/minimum price/i), { target: { value: "9" } });
  fireEvent.click(screen.getByRole("button", { name: "Apply price" }));
  expect(screen.getByRole("alert")).toHaveTextContent(/minimum must not exceed maximum/i);
  fireEvent.click(screen.getByRole("button", { name: "Reset price" }));
  expect(onApply).toHaveBeenLastCalledWith(undefined, undefined);
});
