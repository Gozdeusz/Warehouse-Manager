package pl.warehousemanager.model;

/** Way of delivery and the customer's details of an order (REQ 3.4); the name is saved as one text, "first last". */
public record CustomerData(DeliveryType deliveryType, String firstName, String lastName, String phone,
                           String shippingAddress) {

    public String fullName() {
        return firstName + " " + lastName;
    }
}
