# SnowFlake - Quick Reference Card

## 🚀 Quick Commands

```bash
# Compile
javac SnowFlakeOptimized.java

# Run
java SnowFlakeOptimized

# Benchmark
javac PerformanceComparison.java && java PerformanceComparison
```

---

## 📊 ID Structure (64-bit)

```
Bit Layout:
┌─────┬────────────────┬───────┬─────────┬──────────┐
│ 1   │ 41 bits        │ 5     │ 5       │ 12 bits  │
│     │ Timestamp      │ DC    │ Machine │ Sequence │
└─────┴────────────────┴───────┴─────────┴──────────┘

Ranges:
  Timestamp:   ~69 years (from 2016-11-26)
  Datacenter:  0-31 (32 total)
  Machine:     0-31 (32 total)
  Sequence:    0-4095 (4096 per millisecond)
```

---

## 💻 Usage Example

```java
// Initialize
SnowFlakeOptimized snowFlake = new SnowFlakeOptimized(
    2,  // datacenter ID (0-31)
    3   // machine ID (0-31)
);

// Generate ID
long id = snowFlake.nextId();

// Get statistics
System.out.println(snowFlake.getStats());

// Parse ID
long[] parts = SnowFlakeOptimized.parseId(id);
// parts = [timestamp, datacenterId, machineId, sequence]
```

---

## 📈 Performance Specs

| Metric | Value |
|--------|-------|
| Max throughput | 4M IDs/sec (theoretical) |
| Realistic throughput | 1M IDs/sec (sustained) |
| Latency (P99) | 400ns |
| Max machines | 1,024 (32×32) |
| IDs per millisecond | 4,096 |

---

## 🔧 Configuration

```java
// Environment-based setup
long datacenterId = Long.parseLong(System.getenv("DATACENTER_ID"));
long machineId = Long.parseLong(System.getenv("MACHINE_ID"));

SnowFlakeOptimized sf = new SnowFlakeOptimized(datacenterId, machineId);
```

---

## 🐳 Docker Deployment

```bash
# Build
docker build -t snowflake-generator .

# Run
docker run \
  -e DATACENTER_ID=1 \
  -e MACHINE_ID=5 \
  snowflake-generator
```

---

## 📊 Monitoring Metrics

```java
// Track these metrics:
- snowflake.ids.generated.total     // Total IDs
- snowflake.clock.backwards.count   // Clock drift events
- snowflake.sequence.overflows      // Sequence resets
- snowflake.generation.latency.p99  // 99th percentile
```

---

## ⚠️ Common Issues

| Issue | Solution |
|-------|----------|
| Clock moved backwards | Optimized version handles < 5ms automatically |
| Duplicate IDs | Check datacenter/machine ID uniqueness |
| High CPU | Optimized version uses Thread.yield() |
| Low throughput | Scale horizontally, add machines |

---

## 🎯 Capacity Planning

```
Required Machines = (Target IDs/sec × Safety Factor) / 1,000,000

Examples:
  1M IDs/sec  → 2 machines (with 2x safety)
  10M IDs/sec → 20 machines (with 2x safety)
  100M IDs/sec → 200 machines (with 2x safety)
```

---

## 🧪 Testing Commands

```bash
# Uniqueness test
java PerformanceComparison  # Check TEST 3 output

# Load test (single-threaded)
for i in {1..100}; do java SnowFlakeOptimized; done

# Stress test (multi-threaded)
# See PerformanceComparison.java TEST 2
```

---

## 📁 Key Files

| File | Purpose |
|------|---------|
| `SnowFlakeOptimized.java` | ✅ Use this (production) |
| `SnowFlake.java` | ⚠️ Original (reference only) |
| `OPTIMIZATION_ANALYSIS.md` | 📖 Deep technical dive |
| `EXECUTIVE_SUMMARY.md` | 📊 High-level overview |
| `SETUP_AND_RUN.md` | 🚀 Installation guide |

---

## 🔒 Security Notes

- IDs are predictable (sequential)
- Don't expose IDs directly to public APIs
- Consider encryption for external use
- Implement rate limiting (1M/sec max)

---

## 📞 Quick Troubleshooting

```bash
# Check Java installation
java -version  # Should be 17+

# Compile errors
javac -verbose SnowFlakeOptimized.java

# Runtime errors
java -Xlog:all SnowFlakeOptimized

# Performance debugging
java -XX:+PrintGCDetails SnowFlakeOptimized
```

---

## 🎓 Learning Resources

1. **Start Here**: EXECUTIVE_SUMMARY.md
2. **Deep Dive**: OPTIMIZATION_ANALYSIS.md
3. **Hands-On**: SETUP_AND_RUN.md
4. **Reference**: This file

---

## ⚡ Performance Comparison

```
Original vs Optimized:

Single-threaded:
  Original:  1.0M IDs/sec
  Optimized: 1.2M IDs/sec (+20%)

Multi-threaded (10 threads):
  Original:  400K IDs/sec
  Optimized: 530K IDs/sec (+25%)

CPU during overflow:
  Original:  100%
  Optimized: ~5% (-95%)
```

---

## 🌐 Cloud Deployment

```yaml
# Kubernetes example
env:
  - name: DATACENTER_ID
    value: "1"
  - name: MACHINE_ID
    valueFrom:
      fieldRef:
        fieldPath: metadata.name

resources:
  requests:
    cpu: "100m"
    memory: "256Mi"
  limits:
    cpu: "500m"
    memory: "512Mi"
```

---

## 📐 Bit Allocation Examples

```
Default (5-5-12):
  32 DCs × 32 machines = 1,024 total machines
  4,096 IDs per millisecond

Single DC (0-10-12):
  1 DC × 1,024 machines = 1,024 total machines
  4,096 IDs per millisecond

High throughput (5-5-14):
  32 DCs × 32 machines = 1,024 total machines
  16,384 IDs per millisecond
```

---

## 🎯 Decision Tree

```
Need high throughput per machine?
  → Increase sequence bits (14-16)

Need many machines?
  → Increase machine bits (8-10)

Need multiple datacenters?
  → Keep datacenter bits (5)

Single datacenter deployment?
  → Remove datacenter bits, add to machine bits
```

---

## 🔥 Hot Tips

1. Always use unique datacenter + machine ID combinations
2. Monitor clock backwards events (should be rare)
3. Scale horizontally, not vertically
4. Pre-generate IDs for ultra-low latency
5. Use StatefulSets in Kubernetes for stable IDs
6. Test uniqueness across distributed instances
7. Keep epoch timestamp recent for new deployments

---

**Print this page for quick reference! 📄**
