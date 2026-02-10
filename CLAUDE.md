# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Task Context

This repository is **model_b** of an A/B testing experiment (Task ID: `TASK_10978`). The task involves analyzing and optimizing the [beyondfengyu/SnowFlake](https://github.com/beyondfengyu/SnowFlake) Java implementation of Twitter's Snowflake distributed ID generation algorithm.

The model assigned to this lane is identified by the code name **Lion**.

## The SnowFlake Algorithm

The reference codebase (`SnowFlake.java`) generates unique 64-bit distributed IDs with this bit layout:

```
[ sign (1) | timestamp (41) | datacenterId (5) | machineId (5) | sequence (12) ]
```

- **Epoch**: `START_STMP = 1480166465631L` (custom base timestamp)
- **Max datacenterId / machineId**: 31 each (5 bits → `~(-1L << 5)`)
- **Max sequence per millisecond**: 4095 (12 bits → `~(-1L << 12)`)
- **Thread safety**: `nextId()` is `synchronized`
- **Clock regression guard**: throws `RuntimeException` if current time < `lastStmp`

Key tunable parameters (current 5-5 split between datacenter and machine bits) can be reconfigured depending on deployment topology — shifting bits between datacenter, machine, and sequence fields trades off cluster size vs. throughput per node.

## A/B Testing Infrastructure

This `model_b/` directory sits inside a larger experiment structure:

```
Task8/
├── model_a/          # Counterpart model under test
├── model_b/          # This repo (Lion / claude-churro-v10-p)
├── logs/             # Session transcripts → logs/model_b/session_*.jsonl
├── snapshots/        # ZIP snapshots + git diff patches
├── manifest.json     # Experiment metadata and model assignments
└── submit.py         # Uploads results to Supabase
```

### Session Capture Hooks (`.claude/hooks/`)

Claude Code hooks fire automatically — do not modify them:

| Hook event | Script | Purpose |
|---|---|---|
| `SessionStart` | `capture_session_event.py start` | Records git metadata at session open |
| `Stop` | `process_transcript.py incremental` | Deduplicates and processes partial transcripts |
| `SessionEnd` | `process_transcript.py final` + `capture_session_event.py end` | Final transcript processing, summary generation, git diff |

Processed logs are written to `../logs/model_b/session_<id>.jsonl` (line-delimited JSON, one event per line).

### Manifest

`../manifest.json` drives model lane detection and metadata tagging. `claude_code_capture_utils.py` reads it to resolve `task_id`, `model_lane`, and `model_name` for every logged event.

## Development Commands

This repository has no build system of its own. The reference Java file can be compiled and run directly:

```bash
# Compile the SnowFlake implementation
javac SnowFlake.java

# Run the demo (generates 4096 IDs)
java SnowFlake
```

To work with the experiment infrastructure (Python):

```bash
# Merge multiple sessions into one (run from Task8/ root)
python merge_sessions.py .

# Backfill missing session summaries
python backfill_session_summary.py <path-to-session.jsonl>

# Submit results to Supabase
python submit.py
```

## Optimization Focus Areas

When analyzing and improving the SnowFlake implementation, consider:

1. **Bit allocation trade-offs** — The 5-5-12 split is configurable; adjust for the target deployment scale (more sequence bits = higher single-node throughput; more machine bits = larger cluster support).
2. **Clock regression handling** — The current implementation throws immediately; an alternative is to wait/spin until the clock catches up.
3. **Sequence rollover** — When sequence hits 4095 within one millisecond, `getNextMill()` busy-waits. This is a contention point under extreme load.
4. **Epoch choice** — `START_STMP` determines how many years the 41-bit timestamp field will last (~69 years from epoch). Choose an epoch close to deployment date.
5. **Thread contention** — `synchronized` on the instance method is the simplest safe approach; a `ReentrantLock` or lock-free CAS loop can reduce contention on highly concurrent workloads.
