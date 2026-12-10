CREATE TABLE vehicles (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    owner_id     BIGINT      NOT NULL,
    plate        VARCHAR(8)  NOT NULL,
    model        VARCHAR(80) NOT NULL,
    brand        VARCHAR(80) NOT NULL,
    color        VARCHAR(40) NOT NULL,
    vehicle_type VARCHAR(20) NOT NULL,
    status       VARCHAR(20) NOT NULL,
    created_at   DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_vehicles_plate UNIQUE (plate),
    CONSTRAINT fk_vehicles_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    INDEX idx_vehicles_owner (owner_id)
) ENGINE = InnoDB;

CREATE TABLE tags (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    code           VARCHAR(40) NOT NULL,
    vehicle_id     BIGINT      NOT NULL,
    status         VARCHAR(20) NOT NULL,
    activated_at   DATETIME(6) NULL,
    deactivated_at DATETIME(6) NULL,
    created_at     DATETIME(6) NOT NULL,
    -- MySQL has no partial unique index: this generated column is the vehicle id only while
    -- the tag is ACTIVE (NULL otherwise), so a UNIQUE index enforces "one active tag per vehicle".
    active_vehicle_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 'ACTIVE' THEN vehicle_id END) STORED,
    PRIMARY KEY (id),
    CONSTRAINT uk_tags_code UNIQUE (code),
    CONSTRAINT uk_tags_one_active_per_vehicle UNIQUE (active_vehicle_id),
    CONSTRAINT fk_tags_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles (id),
    INDEX idx_tags_vehicle (vehicle_id)
) ENGINE = InnoDB;
