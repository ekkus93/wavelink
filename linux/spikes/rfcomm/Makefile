CC ?= cc
CFLAGS ?= -O2 -g
PKG_CONFIG ?= pkg-config
.PHONY: all check clean
all: wavelink-rfcomm-probe
wavelink-rfcomm-probe: probe.c
	$(CC) $(CFLAGS) -std=c11 -Wall -Wextra -Werror $$($(PKG_CONFIG) --cflags gio-2.0 bluez) -o $@ $< $$($(PKG_CONFIG) --libs gio-2.0 bluez)
check: wavelink-rfcomm-probe
	./wavelink-rfcomm-probe --self-test
	! ./wavelink-rfcomm-probe invalid 00:00:00:00:00:00
	! ./wavelink-rfcomm-probe 00:00:00:00:00:00 invalid
clean:
	rm -f wavelink-rfcomm-probe
