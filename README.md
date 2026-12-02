#### Quick installation

1. Build the service
    ```shell
    mvn package
    ```
2. Copy the application jar file to root project directory
    ```shell
    mkdir -p target && cp payment-service-stub-app/target/payment-service-stub-app-1.0.0-SNAPSHOT.jar target/
    ```
3. Create registry-network. All services in compose file are in this network. If you needed to use
   real service instead of a mock add it to this network instead:
    ```shell
    docker network create registry-network
    ```
4. Run Docker-compose
    ```shell
    docker-compose up -d
    ```
5. Access container logs:
   ```shell
   docker logs payment-service-stub -f
   ```
6. Go to http://localhost:8080/openapi to open services Swagger, or connect to localhost:5005 with
   remote debug.
7. In case if you need to rebuild the service you also need to remove service docker image:
   ```shell
   docker rmi payment-service-payment-service-stub  -f
   ```
8. To cleanup the mongo use:
   ```shell
   docker exec app-context-mongo mongosh -u admin -p admin --authenticationDatabase admin --eval "db.getSiblingDB('payments').dropDatabase()"
   ```