def call() {

    def serviceList = services()

    pipeline {

        agent {
            label 'WorkerNode'
        }

        parameters {
            choice(
                name: 'SERVICE',
                choices: ['emb-ai', 'sample-webapp'],
                description: 'Select microservice to build'
            )
        }

        tools {
            jdk 'JDK-25'
            maven 'Maven-3.9.12'
        }

        stages {

            stage('Load Configuration') {
                steps {
                    script {
                        def config = serviceList[params.SERVICE]

                        if (config == null) {
                            error "Invalid service selected"
                        }

                        env.GIT_URL = config.gitUrl
                        env.GIT_BRANCH = config.branch
                        env.SONAR_KEY = config.sonarKey

                        echo "Service: ${params.SERVICE}"
                        echo "Repository: ${env.GIT_URL}"
                        echo "Branch: ${env.GIT_BRANCH}"
                        echo "Sonar Key: ${env.SONAR_KEY}"
                    }
                }
            }

            stage('Checkout') {
                steps {
                    git(
                        url: env.GIT_URL,
                        branch: env.GIT_BRANCH,
                        credentialsId: 'github-ssh'
                    )
                }
            }

            stage('Build and Test') {
                steps {
                    configFileProvider([
                        configFile(
                            fileId: 'MAVEN_Settings',
                            variable: 'MAVEN_SETTINGS'
                        )
                    ]) {
                        sh 'mvn clean verify -s "$MAVEN_SETTINGS"'
                    }
                }
            }

            stage('SonarQube Analysis') {
                steps {
                    configFileProvider([
                        configFile(
                            fileId: 'MAVEN_Settings',
                            variable: 'MAVEN_SETTINGS'
                        )
                    ]) {
                        withSonarQubeEnv('MySonar') {
                            sh """
                                mvn sonar:sonar \
                                -Dsonar.projectKey=${SONAR_KEY} \
                                -s "$MAVEN_SETTINGS"
                            """
                        }
                    }
                }
            }

            stage('Quality Gate') {
                steps {
                    timeout(time: 5, unit: 'MINUTES') {
                        waitForQualityGate abortPipeline: true
                    }
                }
            }

            stage('Deploy to JFrog') {
                steps {
                    configFileProvider([
                        configFile(
                            fileId: 'MAVEN_Settings',
                            variable: 'MAVEN_SETTINGS'
                        )
                    ]) {
                        sh 'mvn deploy -DskipTests -s "$MAVEN_SETTINGS"'
                    }
                }
            }
        }
    }
}

