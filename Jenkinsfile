pipeline {
  agent any
  options { timestamps() }

  environment {
    APP_DIR = "FMS_Mohid_App"
  }

  stages {
    stage('Verify Repo Layout') {
      steps {
        sh '''
          echo "Workspace:"
          pwd
          echo "Repo root files:"
          ls -la
          echo "App dir contents:"
          ls -la "$APP_DIR"
        '''
      }
    }

    stage('Build & Test') {
      steps {
        sh '''
          cd "$APP_DIR"

          echo "Ensure mvnw is executable"
          chmod +x mvnw

          echo "Java version:"
          java -version

          echo "Run tests:"
          ./mvnw -q test
        '''
      }
      post {
        always {
          // Works when Surefire generates XML reports
          junit testResults: "${APP_DIR}/target/surefire-reports/*.xml", allowEmptyResults: true
        }
      }
    }

    stage('Package') {
      steps {
        sh '''
          cd "$APP_DIR"
          chmod +x mvnw
          ./mvnw -q -DskipTests package
        '''
      }
    }
  }

  post {
    success { echo "Host-side CI pipeline success ✅" }
    failure { echo "Host-side CI pipeline failed ❌ (check logs above)" }
  }
}
