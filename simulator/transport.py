"""Deterministic ordered byte pipe; logical ticks, not radio timing evidence."""
import random

class Disconnected(ConnectionError):
    pass

class Pipe:
    def __init__(self, seed=0, capacity=4128, max_write=64, max_read=64,
                 bytes_per_tick=64, stall_ticks=(), disconnect_tick=None):
        if min(capacity, max_write, max_read, bytes_per_tick) < 1:
            raise ValueError("positive limits required")
        self.rng = random.Random(seed)
        self.capacity = capacity
        self.max_write = max_write
        self.max_read = max_read
        self.bytes_per_tick = bytes_per_tick
        self.stall_ticks = frozenset(stall_ticks)
        self.disconnect_tick = disconnect_tick
        self.tick = 0
        self.budget = bytes_per_tick
        self.queue = bytearray()
        self.closed = False
        self.peak = 0

    def advance(self):
        self.tick += 1
        self.budget = self.bytes_per_tick
        if self.disconnect_tick is not None and self.tick >= self.disconnect_tick:
            self.close()

    def close(self):
        self.closed = True
        self.queue.clear()

    def write(self, data):
        if self.closed:
            raise Disconnected()
        if self.tick in self.stall_ticks or not self.budget:
            return 0
        count = min(len(data), self.capacity - len(self.queue), self.budget,
                    self.rng.randint(1, self.max_write))
        self.queue.extend(data[:count])
        self.budget -= count
        self.peak = max(self.peak, len(self.queue))
        return count

    def read(self):
        if self.closed:
            raise Disconnected()
        count = min(len(self.queue), self.rng.randint(1, self.max_read))
        data = bytes(self.queue[:count])
        del self.queue[:count]
        return data

class Duplex:
    def __init__(self, seed=0, **limits):
        self.host_to_phone = Pipe(seed=seed, **limits)
        self.phone_to_host = Pipe(seed=seed + 1, **limits)

    def advance(self):
        self.host_to_phone.advance()
        self.phone_to_host.advance()

    def close(self):
        self.host_to_phone.close()
        self.phone_to_host.close()
