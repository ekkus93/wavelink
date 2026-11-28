# WaveLink v1 shared fixtures

Normative source: docs/PROTOCOL.md. Fixtures are UTF-8 JSON with lowercase hex so the source-write bridge can transport them losslessly; decode hex before testing. Each frame is independent. The corpus is deliberately partial until enum membership and accepted SELECT_ACK layout are agreed. Do not treat proposed values as normative. Verify header, payload, semantic interpretation and independent encoders; JSON ordering is not a wire constraint. See docs/PHASE_1_COORDINATION.md.
