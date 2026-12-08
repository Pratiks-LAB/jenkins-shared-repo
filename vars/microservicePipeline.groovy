
def call() {

    def serviceList = services()

    pipeline {

        agent {
            label 'WorkerNode'
        }

        parameters {
            choice(
                name: 'SERVICE',
                choices: ['sample-webapp', 'emb-ai'],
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

                        if (config.pipelineType != 'maven-war') {
                            error "Maven WAR pipeline is not configured for ${params.SERVICE}"
                        }

                        env.GIT_URL = config.gitUrl
                        env.GIT_BRANCH = config.branch
                        env.SONAR_KEY = config.sonarKey

                        env.GROUP_PATH = config.groupPath
                        env.ARTIFACT_ID = config.artifactId
                        env.SNAPSHOT_VERSION = config.snapshotVersion

                        env.JFROG_BASE_URL = config.jfrogBaseUrl

                        env.TOMCAT_HOME = config.tomcatHome
                        env.CONTEXT_PATH = config.contextPath

                        echo "Selected Service: ${params.SERVICE}"
                        echo "Repository: ${env.GIT_URL}"
                        echo "Branch: ${env.GIT_BRANCH}"
                    }
                }
            }

            stage('Checkout') {
                steps {
                    git(
                        url: env.GIT_URL,
                        branch: env.GIT_BRANCH
                    )
                }
            }

            stage('Build and Test') {
                steps {
                    sh 'mvn clean verify'
                }
            }

            stage('SonarQube Analysis') {
                steps {
                    withSonarQubeEnv('MySonar') {
                        sh '''
                            mvn org.sonarsource.scanner.maven:sonar-maven-plugin:5.2.0.4988:sonar \
                            -Dsonar.projectKey="$SONAR_KEY"
                        '''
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

            stage('Deploy SNAPSHOT to JFrog') {
                steps {
                    configFileProvider([
                        configFile(
                            fileId: 'fae969f8-3865-4f94-bbda-54dbc6f7b1d4',
                            variable: 'MAVEN_SETTINGS'
                        )
                    ]) {
                        sh 'mvn deploy -DskipTests -s "$MAVEN_SETTINGS"'
                    }
                }
            }

            stage('Download Latest SNAPSHOT WAR and Deploy') {
                steps {
                    withCredentials([
                        usernamePassword(
                            credentialsId: 'jfrog-creds',
                            usernameVariable: 'ART_USER',
                            passwordVariable: 'ART_PASS'
                        )
                    ]) {
                        sh '''
                            set -eu

                            METADATA_URL="$JFROG_BASE_URL/$GROUP_PATH/$ARTIFACT_ID/$SNAPSHOT_VERSION/maven-metadata.xml"

                            echo "Fetching Maven metadata from Artifactory..."

                            curl -fsS -u "$ART_USER:$ART_PASS" \
                                "$METADATA_URL" -o metadata.xml

                            echo "Parsing timestamp and build number..."

                            TIMESTAMP=$(grep -oPm1 '(?<=<timestamp>)[^<]+' metadata.xml)
                            BUILDNUM=$(grep -oPm1 '(?<=<buildNumber>)[^<]+' metadata.xml)

                            if [ -z "$TIMESTAMP" ] || [ -z "$BUILDNUM" ]; then
                                echo "Could not find SNAPSHOT timestamp/build number"
                                exit 1
                            fi

                            BASE_VERSION="${SNAPSHOT_VERSION%-SNAPSHOT}"

                            WAR_NAME="${ARTIFACT_ID}-${BASE_VERSION}-${TIMESTAMP}-${BUILDNUM}.war"

                            ARTIFACT_URL="$JFROG_BASE_URL/$GROUP_PATH/$ARTIFACT_ID/$SNAPSHOT_VERSION/$WAR_NAME"

                            echo "Latest WAR: $WAR_NAME"

                            echo "Downloading WAR..."

                            curl -fS -u "$ART_USER:$ART_PASS" \
                                "$ARTIFACT_URL" \
                                -o "/tmp/$WAR_NAME"

                            test -s "/tmp/$WAR_NAME"

                            echo "Stopping Tomcat..."

                            sudo "$TOMCAT_HOME/bin/shutdown.sh" || true

                            sleep 5

                            echo "Removing previous deployment..."

                            sudo rm -f "$TOMCAT_HOME/webapps/$CONTEXT_PATH.war"

                            sudo rm -rf "$TOMCAT_HOME/webapps/$CONTEXT_PATH"

                            echo "Copying latest WAR..."

                            sudo cp "/tmp/$WAR_NAME" \
                                "$TOMCAT_HOME/webapps/$CONTEXT_PATH.war"

                            sudo chmod 644 \
                                "$TOMCAT_HOME/webapps/$CONTEXT_PATH.war"

                            echo "Starting Tomcat..."

                            sudo "$TOMCAT_HOME/bin/startup.sh"

                            echo "Deployment completed: $WAR_NAME"

                            rm -f metadata.xml "/tmp/$WAR_NAME"
                        '''
                    }
                }
            }
        }
    }
}
