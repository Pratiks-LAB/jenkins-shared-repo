def call() {
    return [
        'sample-webapp': [
            gitUrl    : 'https://github.com/Pratiks-LAB/sample-webapp.git',
            branch    : 'main',
            sonarKey  : 'sample-webapp',
            artifactId: 'sample-webapp'
        ]
    ]
}
