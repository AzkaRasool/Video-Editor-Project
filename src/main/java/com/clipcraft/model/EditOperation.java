
package com.clipcraft.model;

public class EditOperation {

    private int operationId;
    private int projectId;
    private Integer clipId;
    private String operationType;
    private String parametersJson;
    private String createdAt;

    public EditOperation(int operationId, int projectId,
                         Integer clipId, String operationType,
                         String parametersJson, String createdAt) {

        this.operationId = operationId;
        this.projectId = projectId;
        this.clipId = clipId;
        this.operationType = operationType;
        this.parametersJson = parametersJson;
        this.createdAt = createdAt;
    }

    public int getOperationId() {
        return operationId;
    }

    public int getProjectId() {
        return projectId;
    }

    public Integer getClipId() {
        return clipId;
    }

    public String getOperationType() {
        return operationType;
    }

    public String getParametersJson() {
        return parametersJson;
    }

    public String getCreatedAt() {
        return createdAt;
    }
}
