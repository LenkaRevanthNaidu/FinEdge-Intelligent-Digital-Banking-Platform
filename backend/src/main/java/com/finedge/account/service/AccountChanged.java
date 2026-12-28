package com.finedge.account.service;

import java.util.UUID;

/** An event inside this application only, not a Kafka message. */
record AccountChanged(UUID ownerUserId) {
}
