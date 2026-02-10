# SnowFlake - Distributed ID Generator

Twitter's Snowflake algorithm implementation in Java.

## Overview

The SnowFlake algorithm generates 64-bit IDs suitable for long integer storage, enabling unique ID production in distributed systems with rough ordering.

## ID Structure

The generated 64-bit ID comprises five parts:

```
0 - 41-bit timestamp - 5-bit datacenter ID - 5-bit machine ID - 12-bit sequence number
```

The allocation of 5 bits for datacenter ID and 5 bits for machine ID is flexible. You can adjust based on business needs (e.g., 10 bits for machine ID without datacenter ID).

## Features

- **Unique**: Guaranteed unique IDs across distributed systems
- **Ordered**: IDs are roughly time-ordered
- **High Performance**: Can generate 4096 unique IDs per millisecond per machine
- **Scalable**: Supports up to 32 datacenters with 32 machines each

## Specifications

- **Time Bits (41)**: ~69 years of timestamps
- **Datacenter Bits (5)**: Up to 32 datacenters (0-31)
- **Machine Bits (5)**: Up to 32 machines per datacenter (0-31)
- **Sequence Bits (12)**: 4096 IDs per millisecond per machine

## Performance Characteristics

- **Throughput**: 4,096,000 IDs/second per machine (theoretical)
- **No external dependencies**: No database or coordination service required
- **Low latency**: Nanosecond-level generation time

## Usage Example

```java
SnowFlake snowFlake = new SnowFlake(2, 3); // datacenter=2, machine=3
long id = snowFlake.nextId();
```

## Sample Generated IDs

```
2099698216983
2099698216984
2099698216985
...
```

## Original Reference
[Chinese Documentation](http://www.wolfbe.com/detail/201611/381.html)
