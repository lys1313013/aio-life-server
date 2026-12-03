#!/bin/sh
set -eu

plugins_dir=$1

# 仅移除当前后端不使用的插件。升级 Agent 时按 skywalking-plugin.def 重新核对。
while IFS= read -r jar; do
    rm -- "$plugins_dir/$jar"
done <<'PLUGINS'
apm-activemq-5.x-plugin-9.8.0.jar
apm-activemq-artemis-jakarta-client-2.x-plugin-9.8.0.jar
apm-aerospike-plugin-9.8.0.jar
apm-armeria-0.84.x-plugin-9.8.0.jar
apm-armeria-0.85.x-plugin-9.8.0.jar
apm-armeria-1.0.x-plugin-9.8.0.jar
apm-canal-1.x-plugin-9.8.0.jar
apm-cassandra-java-driver-3.x-plugin-9.8.0.jar
apm-clickhouse-0.3.1-plugin-9.8.0.jar
apm-clickhouse-0.3.2.x-plugin-9.8.0.jar
apm-dubbo-2.7.x-plugin-9.8.0.jar
apm-dubbo-3.x-plugin-9.8.0.jar
apm-dubbo-plugin-9.8.0.jar
apm-elastic-job-2.x-plugin-9.8.0.jar
apm-elasticjob-3.x-plugin-9.8.0.jar
apm-elasticsearch-5.x-plugin-9.8.0.jar
apm-elasticsearch-6.x-plugin-9.8.0.jar
apm-elasticsearch-7.x-plugin-9.8.0.jar
apm-elasticsearch-java-plugin-9.8.0.jar
apm-grizzly-2.x-4.x-work-threadpool-plugin-9.8.0.jar
apm-grizzly-2.x-plugin-9.8.0.jar
apm-h2-1.x-plugin-9.8.0.jar
apm-hbase-1.x-2.x-plugin-9.8.0.jar
apm-influxdb-2.x-plugin-9.8.0.jar
apm-jetty-server-12.x-plugin-9.8.0.jar
apm-jetty-server-plugin-9.8.0.jar
apm-jetty-thread-pool-plugin-9.8.0.jar
apm-kafka-plugin-9.8.0.jar
apm-kylin-jdbc-2.6.x-3.x-4.x-plugin-9.8.0.jar
apm-mariadb-2.x-plugin-9.8.0.jar
apm-mariadb-3.x-plugin-9.8.0.jar
apm-mongodb-2.x-plugin-9.8.0.jar
apm-mongodb-3.x-plugin-9.8.0.jar
apm-mongodb-4.x-plugin-9.8.0.jar
apm-mongodb-5.x-plugin-9.8.0.jar
apm-mssql-jdbc-plugin-9.8.0.jar
apm-mssql-jtds-1.x-plugin-9.8.0.jar
apm-mysql-5.x-plugin-9.8.0.jar
apm-mysql-6.x-plugin-9.8.0.jar
apm-mysql-8.x-plugin-9.8.0.jar
apm-pulsar-2.2-2.7-plugin-9.8.0.jar
apm-pulsar-2.8.x-plugin-9.8.0.jar
apm-rabbitmq-plugin-9.8.0.jar
apm-rocketMQ-5.x-plugin-9.8.0.jar
apm-rocketmq-3.x-plugin-9.8.0.jar
apm-rocketmq-4.x-plugin-9.8.0.jar
apm-rocketmq-client-java-5.x-plugin-9.8.0.jar
apm-servicecomb-java-chassis-2.x-plugin-9.8.0.jar
apm-solrj-7.x-plugin-9.8.0.jar
apm-spring-kafka-1.x-plugin-9.8.0.jar
apm-spring-kafka-2.x-plugin-9.8.0.jar
apm-spring-rabbitmq-plugin-9.8.0.jar
apm-struts2-2.x-plugin-9.8.0.jar
apm-struts2-7.x-plugin-9.8.0.jar
apm-undertow-2.x-plugin-9.8.0.jar
apm-undertow-worker-thread-pool-plugin-9.8.0.jar
apm-xxl-job-2.x-plugin-9.8.0.jar
baidu-brpc-3.x-plugin-9.8.0.jar
baidu-brpc-plugin-9.8.0.jar
dubbo-2.7.x-conflict-patch-9.8.0.jar
dubbo-3.x-conflict-patch-9.8.0.jar
dubbo-conflict-patch-9.8.0.jar
motan-plugin-9.8.0.jar
nats-2.14.x-2.16.5-plugin-9.8.0.jar
sofa-rpc-plugin-9.8.0.jar
thrift-plugin-9.8.0.jar
PLUGINS

TZ=UTC touch -t 198001010000.00 "$plugins_dir"
