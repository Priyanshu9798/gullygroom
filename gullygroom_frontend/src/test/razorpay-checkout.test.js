import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { waitFor } from "@testing-library/react";
import { startVisitCheckout } from "@/features/booking/razorpayCheckout";

let checkoutOptions;
let paymentFailed;
let modal;

class RazorpayFixture {
  constructor(options) {
    checkoutOptions = options;
    modal = this;
    this.close = vi.fn();
  }

  on(event, callback) {
    if (event === "payment.failed") paymentFailed = callback;
  }

  open() {}
}

beforeEach(() => {
  checkoutOptions = null;
  paymentFailed = null;
  modal = null;
  window.Razorpay = RazorpayFixture;
});

afterEach(() => {
  delete window.Razorpay;
  document
    .querySelectorAll('script[src="https://checkout.razorpay.com/v1/checkout.js"]')
    .forEach((s) => s.remove());
  vi.restoreAllMocks();
});

it("creates the server order and verifies a successful Checkout callback", async () => {
  const order = { key: "rzp_test_example", order_id: "order_synthetic", amount: 300 };
  const post = vi.fn(async (path) => (path.endsWith("/order") ? order : { received: true }));

  const pending = startVisitCheckout("visit-synthetic", post);
  await waitFor(() => expect(checkoutOptions).not.toBeNull());

  expect(post).toHaveBeenCalledWith("/visit-synthetic/order");
  expect(checkoutOptions).toMatchObject({
    ...order,
    name: "GullyGroom",
    description: "Test deposit",
  });
  const verification = { razorpay_payment_id: "pay_synthetic" };
  await checkoutOptions.handler(verification);
  await expect(pending).resolves.toBeUndefined();
  expect(post).toHaveBeenCalledWith("/visit-synthetic/verify", verification);
});

it("keeps a closed Checkout recoverable without treating it as payment success", async () => {
  const post = vi.fn(async () => ({ key: "rzp_test_example", order_id: "order_synthetic" }));
  const pending = startVisitCheckout("visit-synthetic", post);
  await waitFor(() => expect(checkoutOptions).not.toBeNull());

  checkoutOptions.modal.ondismiss();
  await expect(pending).rejects.toThrow("Checkout closed. Check payment before retrying.");
  expect(post).toHaveBeenCalledTimes(1);
});

it("closes failed Checkout and leaves capture unverified", async () => {
  const post = vi.fn(async () => ({ key: "rzp_test_example", order_id: "order_synthetic" }));
  const pending = startVisitCheckout("visit-synthetic", post);
  await waitFor(() => expect(paymentFailed).toBeTypeOf("function"));

  paymentFailed();
  await expect(pending).rejects.toThrow("Payment failed. Check payment before retrying.");
  expect(modal.close).toHaveBeenCalledOnce();
  expect(post).toHaveBeenCalledTimes(1);
});

it("does not request a server order when the Checkout script cannot load", async () => {
  delete window.Razorpay;
  const post = vi.fn();
  const pending = startVisitCheckout("visit-synthetic", post);
  const script = await waitFor(() => {
    const element = document.querySelector(
      'script[src="https://checkout.razorpay.com/v1/checkout.js"]',
    );
    expect(element).not.toBeNull();
    return element;
  });

  script.onerror();
  await expect(pending).rejects.toThrow("Checkout unavailable. Please retry.");
  expect(post).not.toHaveBeenCalled();
});
