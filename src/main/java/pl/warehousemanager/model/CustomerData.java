package pl.warehousemanager.model;

/** Way of delivery and the customer's details of an order; the name is saved as one text, "first last". */
public record CustomerData(DeliveryType deliveryType, String firstName, String lastName, String phone,
                           String shippingAddress) {

    /** First and last name as saved in the order. */
    public String fullName() {
        return firstName + " " + lastName;
    }
}
