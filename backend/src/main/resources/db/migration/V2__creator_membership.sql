-- Never infer ownership from timestamps on pre-existing memberships.
ALTER TABLE memberships
    ADD COLUMN creator BIT(1) NOT NULL DEFAULT b'0',
    ADD COLUMN creator_room_id BINARY(16) GENERATED ALWAYS AS
        (CASE WHEN creator = b'1' THEN room_id END) STORED,
    ADD UNIQUE KEY uq_original_creator (creator_room_id);
