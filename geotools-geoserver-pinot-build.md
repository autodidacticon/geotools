### geoserver build instructions

#### pinot-jdbc-client
1. `git clone https://github.com/raft-tech/pinot.git`
1. `git checkout pinot-jdbc`
1. ` mvn clean install -pl pinot-clients/pinot-jdbc-client -am -DskipTests`

#### geotools
1. `git clone https://github.com/raft-tech/geotools.git`, `pinot-jdbc` should be the default branch
1. `mvn clean package -pl modules/plugin/jdbc/jdbc-pinot -am -DskipTests`

#### geoserver
##### local deployment
* separate terminal session:
```
docker run --network host --platform linux/amd64 -it -e GEOSERVER_ADMIN_PASSWORD=test --entrypoint /bin/bash -p 8080:8080 ghcr.io/raft-tech/df-geoserver:1.15.18
```
Copy the geotools jar into the geoserver container:
1. `docker ps` retrieve the running geoserver container id
1. `docker cp ${GEOTOOLS_REPO}/modules/plugin/jdbc/jdbc-pinot/target/gt-jdbc-pinot-34-SNAPSHOT.jar ${GS_CONTAINER_ID}:/usr/local/tomcat/webapps/geoserver/WEB-INF/lib/ `

From the first terminal session, start geoserver:
```shell
/opt/bootstrap.sh
```
Once startup is complete, navigate to `http://localhost:8080/geoserver`

Port forward the pinot broker and controller from k9s and open an ssh tunnel to the vm:
```shell
ssh -N -L 9000:localhost:9000 -L 8099:localhost:8099 raftdev@10.24.10.27
```

Pinot can be added as a data store in geoserver using localhost:9000 as the controller and localhost:8099 as the broker.
Use random values for the username and password (unused but currently required)
![geoserver-pinot-datastore.png](./geoserver-pinot-datastore.png)

##### cluster deployment
1. `docker run --platform linux/amd64 ghcr.io/raft-tech/df-geoserver:1.15.18`
1. `docker ps` retrieve the running geoserver container id
1. `docker cp ${GEOTOOLS_REPO}/modules/plugin/jdbc/jdbc-pinot/target/gt-jdbc-pinot-34-SNAPSHOT.jar ${GS_CONTAINER_ID}:/usr/local/tomcat/webapps/geoserver/WEB-INF/lib/ `
1. `docker commit ${GS_CONTAINER_ID} ghcr.io/raft-tech/df-geoserver:${your-tag}`
1. `docker push ghcr.io/raft-tech/df-geoserver:${your-tag}`

Update the geoserver deployment on the cluster to use the new image tag.