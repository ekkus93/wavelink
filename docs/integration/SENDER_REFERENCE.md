# Reference sender congestion tests

The independent sender model uses virtual milliseconds and the existing frame encoder. It expires not-yet-written audio older than 100 ms, bounds audio/control queue counts, preserves partial frame ordering and original audio sequence/timestamp across skips, prioritizes controls only at frame boundaries, closes a stalled partial stream at 500 ms without replay, and clears pending work on cancellation.

The model is not the Linux production writer, does not prove OS RFCOMM buffering behavior, does not introduce a new wire format, and uses reference queue counts as test choices rather than normative limits. The receiver and actual production sender integration remain separate acceptance gates.
