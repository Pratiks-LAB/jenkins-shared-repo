def call() {
    return [
        'sample-webapp': [
            gitUrl: 'https://github.com/Pratiks-LAB/sample-webapp.git',
            branch: 'main',
            pipelineType: 'maven-war',

            sonarKey: 'Jenkins_Demo',

            groupPath: 'com/example',
            artifactId: 'sample-webapp',
            snapshotVersion: '1.1-SNAPSHOT',

            jfrogBaseUrl: 'http://172.31.42.245:8081/artifactory/libs-snapshot-local',

            tomcatHome: '/opt/tomcat/tomcat-11',
            contextPath: 'sample-webapp'
        ]
    ]
}

