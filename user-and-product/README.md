# User-and-Product

This Maven module groups user/account and product/catalog responsibilities.

## User package
- `com.auction.user`: factories, user manager, password hashing, and user repository contract.
- User models and shared enums remain canonical in `common`.
- Authentication is stateless in `UserManager`; the server keeps identity per client connection.

## Product package
- `com.auction.product.repository.ItemRepository`: product persistence contract.
- `com.auction.product.service.ProductService`: seller-owned product CRUD, validation, and protection against editing/deleting products already attached to an auction.

The module depends on `common` and `engine`, because product management checks whether an item is already referenced by an auction. File-backed implementations live in the separate `storage` module.
