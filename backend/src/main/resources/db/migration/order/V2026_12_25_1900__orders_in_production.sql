-- EP-21: an order moves to In production with the first stage update from a vendor (D-61).
ALTER TABLE orders.sales_order DROP CONSTRAINT sales_order_status_check;
ALTER TABLE orders.sales_order ADD CONSTRAINT sales_order_status_check CHECK (status IN ('PO_RECEIVED',
    'PO_RETURNED', 'CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'CANCELLED'));
