CC ?= cc
CFLAGS ?= -O2 -g
.PHONY: all clean
all: wavelink-sink-probe
wavelink-sink-probe: sink.c
	$(CC) $(CFLAGS) -std=gnu11 -Wall -Wextra -Werror $$(pkg-config --cflags libpipewire-0.3) -o $@ $< $$(pkg-config --libs libpipewire-0.3)
clean:
	rm -f wavelink-sink-probe
