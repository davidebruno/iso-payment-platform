# ============================================================
# Terraform – ISO Payment Platform Infrastructure
# Provider: AWS | Targets: ECS Fargate, RDS Oracle, ElastiCache Redis,
#                          MSK Kafka, DocumentDB (MongoDB-compatible)
# ============================================================

terraform {
  required_version = ">= 1.7"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.40"
    }
  }
  backend "s3" {
    bucket         = "payments-tfstate"
    key            = "iso-payment-platform/terraform.tfstate"
    region         = "eu-west-1"
    encrypt        = true
    dynamodb_table = "payments-tfstate-lock"
  }
}

provider "aws" {
  region = var.aws_region
  default_tags {
    tags = {
      Project     = "iso-payment-platform"
      Environment = var.environment
      ManagedBy   = "Terraform"
      CostCenter  = "payments-engineering"
    }
  }
}

# ── Variables ─────────────────────────────────────────────────────────────────

variable "aws_region"        { default = "eu-west-1" }
variable "environment"       { default = "prod" }
variable "app_name"          { default = "iso-payment-platform" }
variable "container_image"   { description = "ECR image URI" }
variable "db_password"       { sensitive = true }
variable "redis_auth_token"  { sensitive = true }

# ── VPC & Networking ──────────────────────────────────────────────────────────

data "aws_vpc" "payments" {
  tags = { Name = "payments-vpc-${var.environment}" }
}

data "aws_subnets" "private" {
  filter {
    name   = "tag:Tier"
    values = ["private"]
  }
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.payments.id]
  }
}

data "aws_subnets" "public" {
  filter {
    name   = "tag:Tier"
    values = ["public"]
  }
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.payments.id]
  }
}

# ── ECS Cluster ───────────────────────────────────────────────────────────────

resource "aws_ecs_cluster" "payments" {
  name = "${var.app_name}-${var.environment}"

  setting {
    name  = "containerInsights"
    value = "enabled"
  }
}

resource "aws_ecs_cluster_capacity_providers" "payments" {
  cluster_name       = aws_ecs_cluster.payments.name
  capacity_providers = ["FARGATE", "FARGATE_SPOT"]

  default_capacity_provider_strategy {
    capacity_provider = "FARGATE"
    weight            = 1
    base              = 2
  }
}

# ── ECS Task Definition ───────────────────────────────────────────────────────

resource "aws_ecs_task_definition" "payment_service" {
  family                   = var.app_name
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 2048
  memory                   = 4096
  execution_role_arn       = aws_iam_role.ecs_execution.arn
  task_role_arn            = aws_iam_role.ecs_task.arn

  container_definitions = jsonencode([{
    name      = var.app_name
    image     = var.container_image
    essential = true

    portMappings = [{
      containerPort = 8080
      protocol      = "tcp"
    }]

    environment = [
      { name = "SPRING_PROFILES_ACTIVE", value = var.environment },
      { name = "KAFKA_BROKERS",          value = aws_msk_cluster.payments.bootstrap_brokers_tls }
    ]

    secrets = [
      { name = "DB_PASS",      valueFrom = aws_secretsmanager_secret.db_password.arn },
      { name = "REDIS_PASS",   valueFrom = aws_secretsmanager_secret.redis_token.arn }
    ]

    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = "/ecs/${var.app_name}"
        "awslogs-region"        = var.aws_region
        "awslogs-stream-prefix" = "ecs"
      }
    }

    healthCheck = {
      command     = ["CMD-SHELL", "curl -f http://localhost:8080/api/actuator/health || exit 1"]
      interval    = 30
      timeout     = 5
      retries     = 3
      startPeriod = 60
    }
  }])
}

# ── ECS Service ───────────────────────────────────────────────────────────────

resource "aws_ecs_service" "payment_service" {
  name                               = var.app_name
  cluster                            = aws_ecs_cluster.payments.id
  task_definition                    = aws_ecs_task_definition.payment_service.arn
  desired_count                      = 3
  launch_type                        = "FARGATE"
  health_check_grace_period_seconds  = 90
  enable_execute_command             = false

  network_configuration {
    subnets          = data.aws_subnets.private.ids
    security_groups  = [aws_security_group.app.id]
    assign_public_ip = false
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.app.arn
    container_name   = var.app_name
    container_port   = 8080
  }

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  lifecycle {
    ignore_changes = [desired_count]
  }
}

# ── Auto Scaling ──────────────────────────────────────────────────────────────

resource "aws_appautoscaling_target" "payment_service" {
  max_capacity       = 20
  min_capacity       = 3
  resource_id        = "service/${aws_ecs_cluster.payments.name}/${aws_ecs_service.payment_service.name}"
  scalable_dimension = "ecs:service:DesiredCount"
  service_namespace  = "ecs"
}

resource "aws_appautoscaling_policy" "cpu" {
  name               = "${var.app_name}-cpu-scaling"
  policy_type        = "TargetTrackingScaling"
  resource_id        = aws_appautoscaling_target.payment_service.resource_id
  scalable_dimension = aws_appautoscaling_target.payment_service.scalable_dimension
  service_namespace  = aws_appautoscaling_target.payment_service.service_namespace

  target_tracking_scaling_policy_configuration {
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
    target_value       = 65.0
    scale_in_cooldown  = 120
    scale_out_cooldown = 30
  }
}

# ── RDS Oracle 23ai ───────────────────────────────────────────────────────────

resource "aws_db_instance" "oracle" {
  identifier                  = "${var.app_name}-oracle-${var.environment}"
  engine                      = "oracle-ee"
  engine_version              = "23"
  license_model               = "bring-your-own-license"
  instance_class              = "db.r8g.2xlarge"
  allocated_storage           = 500
  max_allocated_storage       = 2000
  storage_type                = "io2"
  iops                        = 10000
  storage_encrypted           = true
  db_name                     = "PAYMENTS"
  username                    = "payments_admin"
  password                    = var.db_password
  multi_az                    = true
  backup_retention_period     = 35
  backup_window               = "03:00-04:00"
  maintenance_window          = "sun:04:00-sun:05:00"
  deletion_protection         = true
  performance_insights_enabled = true
  monitoring_interval         = 60
  vpc_security_group_ids      = [aws_security_group.oracle_db.id]
  db_subnet_group_name        = aws_db_subnet_group.main.name

  tags = { Name = "payments-oracle-${var.environment}" }
}

# ── ElastiCache Redis (Cluster Mode) ─────────────────────────────────────────

resource "aws_elasticache_replication_group" "redis" {
  replication_group_id       = "${var.app_name}-redis"
  description                = "ISO Payment Platform Redis cluster"
  node_type                  = "cache.r7g.large"
  num_cache_clusters         = 3
  automatic_failover_enabled = true
  multi_az_enabled           = true
  engine_version             = "7.2"
  parameter_group_name       = "default.redis7"
  at_rest_encryption_enabled = true
  transit_encryption_enabled = true
  auth_token                 = var.redis_auth_token
  subnet_group_name          = aws_elasticache_subnet_group.main.name
  security_group_ids         = [aws_security_group.redis.id]

  log_delivery_configuration {
    destination      = aws_cloudwatch_log_group.redis.name
    destination_type = "cloudwatch-logs"
    log_format       = "text"
    log_type         = "slow-log"
  }
}

# ── MSK Kafka ─────────────────────────────────────────────────────────────────

resource "aws_msk_cluster" "payments" {
  cluster_name           = "${var.app_name}-kafka-${var.environment}"
  kafka_version          = "3.6.0"
  number_of_broker_nodes = 6

  broker_node_group_info {
    instance_type  = "kafka.m5.2xlarge"
    client_subnets = data.aws_subnets.private.ids
    storage_info {
      ebs_storage_info { volume_size = 1000 }
    }
    security_groups = [aws_security_group.kafka.id]
  }

  encryption_info {
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }

  configuration_info {
    arn      = aws_msk_configuration.payments.arn
    revision = aws_msk_configuration.payments.latest_revision
  }

  open_monitoring {
    prometheus {
      jmx_exporter  { enabled_in_broker = true }
      node_exporter { enabled_in_broker = true }
    }
  }
}

resource "aws_msk_configuration" "payments" {
  name          = "${var.app_name}-kafka-config"
  kafka_versions = ["3.6.0"]

  server_properties = <<-EOF
    auto.create.topics.enable=false
    default.replication.factor=3
    min.insync.replicas=2
    num.partitions=6
    log.retention.hours=168
    compression.type=snappy
    message.max.bytes=5242880
  EOF
}

# ── Secrets Manager ───────────────────────────────────────────────────────────

resource "aws_secretsmanager_secret" "db_password" {
  name                    = "${var.app_name}/db-password"
  recovery_window_in_days = 7
}

resource "aws_secretsmanager_secret" "redis_token" {
  name                    = "${var.app_name}/redis-auth-token"
  recovery_window_in_days = 7
}

# ── Outputs ───────────────────────────────────────────────────────────────────

output "kafka_bootstrap_brokers_tls" {
  value     = aws_msk_cluster.payments.bootstrap_brokers_tls
  sensitive = true
}

output "oracle_endpoint" {
  value = aws_db_instance.oracle.endpoint
}

output "redis_endpoint" {
  value = aws_elasticache_replication_group.redis.primary_endpoint_address
}
