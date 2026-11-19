# import base image
#FROM openjdk:17
FROM bellsoft/liberica-openjdk-alpine:17.0.6

#set working directory
WORKDIR /workspace

# create working folders
RUN mkdir data

# copy application jar
# ARG JAR_FILE=target/*.jar
# COPY ${JAR_FILE} /workspace/lambda-rest-service.jar
COPY maven/*.jar lambda-rest-service.jar

# add application user, give them user rights for the working folder
# method depends on available commands
#RUN groupadd --gid 1000 cdbuser && useradd --uid 1000 --gid cdbuser --shell /bin/bash --create-home cdbuser
RUN addgroup -S cdbuser && adduser -S cdbuser -G cdbuser
RUN chown -R cdbuser:cdbuser /workspace

# switch to application user
USER cdbuser:cdbuser

# set port as exposed container port
EXPOSE 8080

# set folder as docker volume mounting point
VOLUME /workspace/data

# set entry point and params
ENTRYPOINT ["java","-jar","lambda-rest-service.jar"]