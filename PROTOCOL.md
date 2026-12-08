# Image Conversion Protocol (ICP) v1 — over TCP, default port 5000

All integers are big-endian (Java DataInputStream/DataOutputStream default).
A connection can carry many requests one after another.

## Request (client -> server)
| Field        | Size | Notes                                  |
|--------------|------|----------------------------------------|
| magic        | 2 B  | 0x494D ("IM")                          |
| version      | 1 B  | 1                                      |
| command      | 1 B  | 1 = CONVERT, 2 = COMPRESS, 3 = COMPRESS_TARGET |
| target fmt   | 1 B  | 1 = JPG, 2 = PNG, 3 = BMP              |
| quality      | 1 B  | 0-100 (used for JPG/PNG)               |
| filename len | 2 B  | unsigned                               |
| filename     | n B  | UTF-8                                  |
| payload size | 4 B  | 1 .. 10,485,760                        |
| payload      | m B  | raw image bytes                        |
| target bytes | 4 B  | present only when command = 3          |

## Response (server -> client)
| Field         | Size | Notes                                   |
|---------------|------|-----------------------------------------|
| status        | 1 B  | 0 OK, 1 bad format, 2 bad image, 3 too large, 4 bad request |
| original size | 4 B  | bytes received                          |
| new size      | 4 B  | bytes of converted image (0 on error)   |
| process time  | 4 B  | milliseconds                            |
| body          | var  | OK: `new size` bytes of image. Error: writeUTF(message) |

## Rules
- Server closes the connection after an error it cannot recover from
  (bad magic, bad size) because the stream is out of sync.
- Input payloads are limited to 10 MB; decoded images are limited to 40 million pixels.
- A target-size request returns an image-processing error when the target cannot be met without shrinking below 16x16 pixels.
- Read payloads with readFully() — never a single read().
- Read timeout: 30 s per connection.
