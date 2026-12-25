-- EP-24 (D-70): an order is Dispatched when its shipment is booked (every dispatch gate passed) and Delivered on
-- proof of delivery.
ALTER TABLE orders.sales_order DROP CONSTRAINT sales_order_status_check;
ALTER TABLE orders.sales_order ADD CONSTRAINT sales_order_status_check CHECK (status IN ('PO_RECEIVED',
    'PO_RETURNED', 'CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED',
    'DELIVERED', 'CANCELLED'));
