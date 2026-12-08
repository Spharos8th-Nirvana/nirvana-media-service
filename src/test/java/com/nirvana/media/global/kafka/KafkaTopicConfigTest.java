package com.nirvana.media.global.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.Test;

class KafkaTopicConfigTest {

	private final KafkaTopicConfig config = new KafkaTopicConfig(3);

	@Test
	void 원본_토픽은_파티션_3개_보존_7일로_만든다() {
		NewTopic topic = config.mediaLifecycleTopic("nirvana.media.media-lifecycle");

		assertThat(topic.name()).isEqualTo("nirvana.media.media-lifecycle");
		assertThat(topic.numPartitions()).isEqualTo(3);
		assertThat(topic.replicationFactor()).isEqualTo((short) 3);
		assertThat(topic.configs()).containsEntry("retention.ms", "604800000");
	}

	@Test
	void DLT는_파티션_3개_보존_14일로_만든다() {
		NewTopic topic = config.mediaLifecycleDltTopic("nirvana.dlt.nirvana-media");

		assertThat(topic.name()).isEqualTo("nirvana.dlt.nirvana-media");
		assertThat(topic.numPartitions()).isEqualTo(3);
		assertThat(topic.replicationFactor()).isEqualTo((short) 3);
		assertThat(topic.configs()).containsEntry("retention.ms", "1209600000");
	}
}
