package com.couzydrezz.cart.api;

import java.util.List;

/** Checkout-facing cart operations; order concerns never touch cart tables directly. */
public interface CartCheckoutPort {

    List<CartLine> findLines(long userId);

    void clear(long userId);
}
