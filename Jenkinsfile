pipeline {
    agent any

    options {
        disableConcurrentBuilds()          // two deployments at once would fight each other
        timeout(time: 20, unit: 'MINUTES')
        timestamps()
    }

    environment {
        TEST_DB = "backup-monitor-test-db-${BUILD_NUMBER}"
        ORACLE_DB = "backup-monitor-test-oracle-${BUILD_NUMBER}"
        // These databases only exist while the tests run, so their password isn't a secret.
        TEST_DB_USER = 'postgres'
        TEST_DB_PASSWORD = 'test'
    }

    stages {
        stage('Test databases') {
            steps {
                // Oracle takes longer to start. It gets ready while the three builds run.
                sh '''
                    docker run --detach --rm --name "$ORACLE_DB" --network backup-monitor_default \
                        container-registry.oracle.com/database/free:23.26.4.0-lite
                '''
                sh '''
                    docker run --detach --rm --name "$TEST_DB" --network backup-monitor_default \
                        --env POSTGRES_PASSWORD="$TEST_DB_PASSWORD" postgres:18.7-alpine
                    timeout 60 sh -c 'until docker exec "$TEST_DB" pg_isready -h 127.0.0.1 -U postgres; do sleep 1; done'
                    for name in maven gradle ant; do
                        docker exec "$TEST_DB" createdb -U postgres "$name"
                    done
                '''
            }
        }

        // The same source code, built and tested by the three tools. Each has its own
        // database and its own output folder, so they can run at the same time.
        stage('Build and test') {
            parallel {
                stage('Maven') {
                    steps {
                        sh 'TEST_DB_URL="jdbc:postgresql://$TEST_DB/maven" mvn -B -ntp clean verify'
                    }
                    post {
                        always {
                            junit 'target/surefire-reports/*.xml, target/failsafe-reports/TEST-*.xml'
                        }
                    }
                }
                stage('Gradle') {
                    steps {
                        sh 'TEST_DB_URL="jdbc:postgresql://$TEST_DB/gradle" sh gradlew --no-daemon --console=plain clean build integrationTest'
                    }
                    post {
                        always {
                            junit 'build/test-results/**/*.xml'
                        }
                    }
                }
                stage('Ant') {
                    steps {
                        sh 'TEST_DB_URL="jdbc:postgresql://$TEST_DB/ant" ant clean verify'
                    }
                    post {
                        always {
                            junit 'ant-build/test-reports/*.xml, ant-build/integration-test-reports/*.xml'
                        }
                    }
                }
            }
        }

        // The same integration tests, already compiled by Maven, against Oracle.
        stage('Oracle') {
            environment {
                TEST_DB_URL = "jdbc:oracle:thin:@//${ORACLE_DB}:1521/FREEPDB1"
                TEST_DB_USER = 'backups'
            }
            steps {
                sh '''
                    timeout 240 sh -c 'until [ "$(docker inspect --format "{{.State.Health.Status}}" "$ORACLE_DB")" = healthy ]; do sleep 2; done'
                    docker exec --interactive "$ORACLE_DB" sqlplus -S -L / as sysdba < scripts/create-oracle-user.sql
                    mvn -B -ntp failsafe:integration-test failsafe:verify
                '''
            }
            post {
                always {
                    junit 'target/failsafe-reports/TEST-*.xml'
                }
            }
        }

        stage('Compare builds') {
            steps {
                sh 'bash scripts/compare-builds.sh'
            }
        }

        stage('Alert rules') {
            steps {
                sh 'promtool check config prometheus/prometheus.yml'
                sh 'promtool test rules prometheus/alerts.test.yml'
                sh 'amtool check-config alertmanager/alertmanager.yml'
            }
        }

        stage('Image and deployment') {
            environment {
                APP_VERSION = "${BUILD_NUMBER}"
                DB_PASSWORD = credentials('db-password')
                BACKUP_TOKEN = credentials('backup-token')
                // Compose checks every variable in the file, but this job only touches "app".
                GRAFANA_DB_PASSWORD = 'not-used-here'
                GRAFANA_ADMIN_PASSWORD = 'not-used-here'
                ELASTIC_PASSWORD = 'not-used-here'
                JENKINS_ADMIN_PASSWORD = 'not-used-here'
            }
            stages {
                stage('Docker image') {
                    steps {
                        sh 'docker compose build app'
                    }
                }
                stage('Deploy') {
                    steps {
                        // --wait fails if the new container doesn't become healthy.
                        sh 'docker compose up --detach --no-deps --wait app'
                    }
                }
                stage('Smoke test') {
                    steps {
                        sh 'BACKUP_MONITOR_URL=http://app:8080 bash scripts/smoke-test.sh'
                    }
                }
            }
        }
    }

    post {
        always {
            sh 'docker rm --force --volumes "$TEST_DB" "$ORACLE_DB" || true'
        }
        success {
            archiveArtifacts artifacts: 'target/backup-monitor.jar, target/lib/*.jar', fingerprint: true
        }
    }
}
