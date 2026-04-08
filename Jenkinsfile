// ============================================================
// Jenkinsfile – ISO Payment Platform CI/CD Pipeline
// Stages: Checkout → Build → Test → SonarQube → Docker → Deploy
// ============================================================

pipeline {

    agent {
        kubernetes {
            label 'payments-build-agent'
            defaultContainer 'maven'
            yaml """
apiVersion: v1
kind: Pod
spec:
  containers:
  - name: maven
    image: maven:3.9-eclipse-temurin-21-alpine
    command: [cat]
    tty: true
    resources:
      requests: { memory: "2Gi", cpu: "1" }
      limits:   { memory: "4Gi", cpu: "2" }
    volumeMounts:
    - name: maven-cache
      mountPath: /root/.m2
  - name: docker
    image: docker:24-dind
    securityContext:
      privileged: true
  volumes:
  - name: maven-cache
    persistentVolumeClaim:
      claimName: maven-cache-pvc
"""
        }
    }

    environment {
        APP_NAME        = 'iso-payment-platform'
        ECR_REGISTRY    = credentials('ecr-registry-url')
        SONAR_TOKEN     = credentials('sonarqube-token')
        SONAR_URL       = 'https://sonarcloud.io'
        DEPLOY_ENV      = "${env.BRANCH_NAME == 'main' ? 'prod' : 'staging'}"
        IMAGE_TAG       = "${env.BUILD_NUMBER}-${env.GIT_COMMIT.take(7)}"
    }

    options {
        timeout(time: 45, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '20'))
        disableConcurrentBuilds()
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_COMMIT_MSG = sh(
                        script: 'git log -1 --format=%s',
                        returnStdout: true
                    ).trim()
                }
            }
        }

        stage('Build') {
            steps {
                sh 'mvn clean compile -B -T 4 --no-transfer-progress'
            }
            post {
                failure { slackSend(color: 'danger', message: "❌ Build FAILED: ${env.JOB_NAME} #${env.BUILD_NUMBER}") }
            }
        }

        stage('Test & Coverage') {
            steps {
                sh '''
                    mvn test \
                        -B \
                        --no-transfer-progress \
                        -Dspring.profiles.active=test
                '''
            }
            post {
                always {
                    junit '**/target/surefire-reports/*.xml'
                    jacoco(
                        execPattern: '**/target/jacoco.exec',
                        classPattern: '**/target/classes',
                        sourcePattern: '**/src/main/java',
                        minimumInstructionCoverage: '80',
                        minimumBranchCoverage: '75'
                    )
                }
            }
        }

        stage('SonarQube Analysis') {
            when { anyOf { branch 'main'; branch 'develop'; changeRequest() } }
            steps {
                withSonarQubeEnv('SonarCloud') {
                    sh """
                        mvn sonar:sonar \
                            -B \
                            --no-transfer-progress \
                            -Dsonar.projectKey=${APP_NAME} \
                            -Dsonar.organization=payments-org \
                            -Dsonar.host.url=${SONAR_URL} \
                            -Dsonar.token=${SONAR_TOKEN} \
                            -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml
                    """
                }
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Package') {
            steps {
                sh 'mvn package -B -DskipTests --no-transfer-progress'
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }

        stage('Docker Build & Push') {
            when { anyOf { branch 'main'; branch 'develop' } }
            steps {
                container('docker') {
                    sh """
                        docker build \
                            --build-arg JAR_FILE=target/${APP_NAME}-*.jar \
                            --label git.commit=${env.GIT_COMMIT} \
                            --label build.number=${env.BUILD_NUMBER} \
                            -t ${ECR_REGISTRY}/${APP_NAME}:${IMAGE_TAG} \
                            -t ${ECR_REGISTRY}/${APP_NAME}:latest \
                            .

                        aws ecr get-login-password --region eu-west-1 | \
                            docker login --username AWS --password-stdin ${ECR_REGISTRY}

                        docker push ${ECR_REGISTRY}/${APP_NAME}:${IMAGE_TAG}
                        docker push ${ECR_REGISTRY}/${APP_NAME}:latest
                    """
                }
            }
        }

        stage('Deploy to Staging') {
            when { branch 'develop' }
            steps {
                sh """
                    terraform -chdir=infrastructure init -reconfigure \
                        -backend-config="key=${APP_NAME}/staging/terraform.tfstate"
                    terraform -chdir=infrastructure apply -auto-approve \
                        -var="environment=staging" \
                        -var="container_image=${ECR_REGISTRY}/${APP_NAME}:${IMAGE_TAG}"
                """
            }
        }

        stage('Integration Tests') {
            when { branch 'develop' }
            steps {
                sh 'mvn verify -P integration-tests -B --no-transfer-progress'
            }
            post {
                always {
                    junit '**/target/failsafe-reports/*.xml'
                }
            }
        }

        stage('Deploy to Production') {
            when { branch 'main' }
            input {
                message "Deploy ${IMAGE_TAG} to PRODUCTION?"
                ok      "Deploy"
                submitter "payments-team-leads"
            }
            steps {
                sh """
                    terraform -chdir=infrastructure init -reconfigure
                    terraform -chdir=infrastructure apply -auto-approve \
                        -var="environment=prod" \
                        -var="container_image=${ECR_REGISTRY}/${APP_NAME}:${IMAGE_TAG}"
                """
            }
            post {
                success {
                    slackSend(color: 'good',
                        message: "✅ Deployed ${APP_NAME}:${IMAGE_TAG} to PRODUCTION")
                }
                failure {
                    slackSend(color: 'danger',
                        message: "🚨 PRODUCTION deployment FAILED: ${APP_NAME}:${IMAGE_TAG}")
                }
            }
        }
    }

    post {
        always {
            cleanWs()
        }
    }
}
