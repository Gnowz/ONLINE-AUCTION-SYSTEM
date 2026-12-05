# Auction Management (Java / Spring Boot)

Module **A – Auction management** cua ung dung dau gia truc tuyen.

## Chuc nang
| Yeu cau | Noi thuc hien |
|---|---|
| Tao phien dau gia | `POST /api/auctions` |
| Lien ket phien voi san pham | truong `productId` (1 san pham chi co 1 phien dang mo) |
| Gia khoi diem | `startingPrice` |
| Buoc gia | `bidIncrement` (gia hop le >= gia hien tai + buoc gia) |
| Thoi gian bat dau / ket thuc | `startTime`, `endTime` |
| Quan ly trang thai | `SCHEDULED -> ACTIVE -> CLOSED`, hoac `CANCELLED` |
| Tu dong dong khi het gio | `AuctionScheduler` (quet moi 1 giay) |
| Xac dinh nguoi thang | `GET /api/auctions/{id}/winner` (bid cao nhat, bang gia thi ai dat truoc) |

## Chay
Yeu cau: JDK 17+, Maven 3.9+

```bash
mvn spring-boot:run
mvn test
```
H2 console: http://localhost:8080/h2-console (JDBC URL: `jdbc:h2:mem:auctiondb`, user `sa`).

## API
| Method | URL | Mo ta |
|---|---|---|
| POST | `/api/products` | Tao san pham |
| GET | `/api/products` | Danh sach san pham |
| POST | `/api/auctions` | Tao phien |
| GET | `/api/auctions?status=ACTIVE` | Danh sach (loc theo trang thai) |
| GET | `/api/auctions/{id}` | Chi tiet |
| PUT | `/api/auctions/{id}` | Sua thong so (chi khi `SCHEDULED`) |
| POST | `/api/auctions/{id}/cancel` | Huy phien |
| POST | `/api/auctions/{id}/close` | Dong thu cong (admin) |
| GET | `/api/auctions/{id}/winner` | Nguoi thang cuoc |
| POST | `/api/auctions/{id}/bids` | Dat gia (ban toi thieu de test) |

## Vi du
```bash
curl -X POST localhost:8080/api/products -H "Content-Type: application/json" \
  -d '{"name":"Dong ho Omega","description":"Hang suu tam"}'

curl -X POST localhost:8080/api/auctions -H "Content-Type: application/json" \
  -d '{"productId":1,"startingPrice":1000,"bidIncrement":50,
       "startTime":"2026-12-05T20:00:00","endTime":"2026-12-05T21:00:00"}'

curl -X POST localhost:8080/api/auctions/1/bids -H "Content-Type: application/json" \
  -d '{"bidderId":7,"amount":1000}'

curl localhost:8080/api/auctions/1/winner
```

## Ghi chu thiet ke
- Dung khoa dong (`PESSIMISTIC_WRITE`) khi dat gia / dong phien de tranh race condition.
- Thoi gian dung `LocalDateTime` theo mui gio may chu.
- `Bid` va `placeBid` chi la ban toi thieu; module dat gia day du do thanh vien khac lam.
