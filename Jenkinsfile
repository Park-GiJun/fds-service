pipeline {
    agent any

    options {
        disableConcurrentBuilds()
        timeout(time: 10, unit: 'MINUTES')
    }

    stages {
        stage('Kafka Topics') {
            steps {
                sh 'bash infra/kafka/create-topics.sh'
            }
        }
    }
}
