package org.openimmunizationsoftware.pt.api.v1.resource;

import java.util.UUID;

import javax.ws.rs.Consumes;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.api.common.ApiRequestContext;
import org.openimmunizationsoftware.pt.api.common.HibernateRequestContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolRegistry;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * A single MCP endpoint hosted inside Dandelion Daily itself, per
 * docs/Dandelion_Daily_AI_Integration_Assessment.md section 4-5 (Phase 0).
 * Hand-rolls the minimal MCP JSON-RPC surface (initialize, tools/list,
 * tools/call) rather than pulling in an SDK, since this app is on the
 * javax.* / Jersey 2 stack and the declared tool surface is intentionally
 * small (assessment section 6, decision 12).
 *
 * <p>Reuses the existing /api/* infrastructure as-is: HibernateSessionFilter
 * already wraps this whole request in one Session/Transaction, and
 * ApiKeyAuthFilter already authenticates the caller and binds
 * ApiRequestContext before this resource method runs.
 *
 * <p>Session-id handling is intentionally minimal: an Mcp-Session-Id is
 * issued on initialize for clients that expect one, but is not strictly
 * enforced on later calls, since every call is independently authenticated
 * by the X-Api-Key header regardless. This is a deliberate simplification
 * for a single trusted local client, not a full session lifecycle.
 */
@Path("/v1/mcp")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Hidden
public class McpResource {

    private static final String PROTOCOL_VERSION = "2025-06-18";
    private static final String SERVER_NAME = "dandelion-daily-mcp";
    private static final String SERVER_VERSION = "0.1.0";

    private final ObjectMapper mapper = new ObjectMapper();
    private final McpToolRegistry registry = new McpToolRegistry();

    @POST
    public Response handle(String rawBody) {
        JsonNode request;
        try {
            request = mapper.readTree(rawBody == null ? "" : rawBody);
        } catch (Exception parseError) {
            return Response.ok((Object) errorResponse(null, -32700, "Parse error")).build();
        }
        if (request == null || !request.isObject()) {
            return Response.ok((Object) errorResponse(null, -32700, "Parse error")).build();
        }

        JsonNode idNode = request.get("id");
        String method = request.hasNonNull("method") ? request.get("method").asText() : null;
        JsonNode params = request.get("params");
        boolean isNotification = idNode == null;

        if (method == null) {
            if (isNotification) {
                return Response.status(Response.Status.ACCEPTED).build();
            }
            return Response.ok((Object) errorResponse(idNode, -32600, "Invalid Request")).build();
        }

        if (isNotification) {
            // Notifications (e.g. notifications/initialized) get no JSON-RPC response.
            return Response.status(Response.Status.ACCEPTED).build();
        }

        try {
            if ("initialize".equals(method)) {
                return respondWithSession(successResponse(idNode, buildInitializeResult(params)));
            }
            if ("ping".equals(method)) {
                return Response.ok((Object) successResponse(idNode, mapper.createObjectNode())).build();
            }
            if ("tools/list".equals(method)) {
                return Response.ok((Object) successResponse(idNode, buildToolsListResult())).build();
            }
            if ("tools/call".equals(method)) {
                return Response.ok((Object) successResponse(idNode, callTool(params))).build();
            }
            return Response.ok((Object) errorResponse(idNode, -32601, "Method not found: " + method)).build();
        } catch (McpToolException unknownTool) {
            return Response.ok((Object) errorResponse(idNode, -32602, unknownTool.getMessage())).build();
        } catch (RuntimeException unexpected) {
            // Always log server-side: the message alone can be null (e.g.
            // UnsupportedOperationException), which otherwise leaves no trail to debug from.
            unexpected.printStackTrace(System.err);
            String detail = unexpected.getMessage() != null ? unexpected.getMessage()
                    : unexpected.getClass().getName();
            return Response.ok((Object) errorResponse(idNode, -32603, "Internal error: " + detail)).build();
        }
    }

    private Response respondWithSession(ObjectNode response) {
        return Response.ok((Object) response)
                .header("Mcp-Session-Id", UUID.randomUUID().toString())
                .build();
    }

    /** Sent with initialize: how an agent plans with Dandelion. */
    static final String SERVER_INSTRUCTIONS = "Dandelion plans by days, not by the clock. "
            + "Every action is one of three kinds, by how much of the person's attention it needs: start an "
            + "agent (the person starts or points an agent at a task and checks on it: about 5 minutes, "
            + "attentionMode CONCURRENT); review (the person reads what an agent produced and gives feedback "
            + "or decides: 10-15 minutes); or focus work (dedicated concentration: thinking, writing, a hard "
            + "decision, hands-on work, whose size and day you work out with the person). Estimates are the "
            + "person's attention only, never an agent's run time. "
            + "Schedule start and review actions for today, while the idea is fresh. If today is full, make "
            + "them Might today, not a later day: a small step that waits gets forgotten. A later date needs "
            + "a reason written in the notes: waiting on someone, tied to a date or meeting, or the person "
            + "asked for it. "
            + "When work alternates between agent steps and reviews, create only the next step, not the "
            + "chain: keep the rest of the sequence in the plan or the notes, and create the following step "
            + "when this one closes. "
            + "Fit each day to its total (get_planning_context dayLoad: availableMinutes against plannedMinutes) "
            + "by moving focus work, not short steps. For focus work, choose the day and bucket: Committed "
            + "(it must be done that day), Will (planned for the day) or Might (if there is room), and move "
            + "what doesn't fit to a named day. If an action has a movedCount of 2 or more, don't move it "
            + "again: ask the person to do it now, drop it, or keep it as WOULD_LIKE_TO. Within a bucket, order by value with apply_changes "
            + "order_day: what matters most to what the person is doing goes first. "
            + "Never place work around meetings or at a time of day, and don't write notes like 'start it "
            + "before the 10:00 meeting' or 'review between meetings': available time is a daily total, and "
            + "you don't know when the person starts, stops or takes breaks. Advice such as 'get this done "
            + "today so you're ready for tomorrow' is the right kind: it makes the action Committed. "
            + "Meetings (WILL_MEET) keep their start-time order. processStage (FIRST, SECOND, PENULTIMATE, "
            + "LAST) is set on templates and fixes an action at the start or end of the day: read it, never "
            + "set it, and don't reprioritize those actions. attentionMode CONCURRENT is a mode, not a time.";

    private ObjectNode buildInitializeResult(JsonNode params) {
        ObjectNode result = mapper.createObjectNode();
        String requestedVersion = params != null && params.hasNonNull("protocolVersion")
                ? params.get("protocolVersion").asText()
                : PROTOCOL_VERSION;
        result.put("protocolVersion", requestedVersion);
        ObjectNode capabilities = mapper.createObjectNode();
        capabilities.set("tools", mapper.createObjectNode());
        result.set("capabilities", capabilities);
        ObjectNode serverInfo = mapper.createObjectNode();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);
        result.set("serverInfo", serverInfo);
        result.put("instructions", SERVER_INSTRUCTIONS);
        return result;
    }

    private ObjectNode buildToolsListResult() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = mapper.createArrayNode();
        for (McpTool tool : registry.list()) {
            ObjectNode toolNode = mapper.createObjectNode();
            toolNode.put("name", tool.getName());
            toolNode.put("description", tool.getDescription());
            toolNode.set("inputSchema", mapper.valueToTree(tool.getInputSchema()));
            tools.add(toolNode);
        }
        result.set("tools", tools);
        return result;
    }

    private ObjectNode callTool(JsonNode params) {
        if (params == null || !params.hasNonNull("name")) {
            throw new McpToolException("invalid_params", "\"params.name\" is required.");
        }
        String toolName = params.get("name").asText();
        McpTool tool = registry.require(toolName);
        JsonNode arguments = params.get("arguments");

        ApiRequestContext.ApiClientInfo client = ApiRequestContext.getCurrentClient();
        if (client.getWorkspaceId() == null || client.getWorkspaceId().intValue() <= 0) {
            return toolErrorResult("forbidden", "This API client has no workspace scope.");
        }
        Session session = HibernateRequestContext.getCurrentSession();
        McpToolContext context = new McpToolContext(session, client.getWorkspaceId().intValue(),
                client.getUsername(), client.getAgentName());

        try {
            Object value = tool.call(arguments, context);
            return toolSuccessResult(value);
        } catch (McpToolException toolError) {
            rollbackIfActive(session);
            return toolErrorResult(toolError.getCode(), toolError.getMessage());
        } catch (RuntimeException unexpected) {
            rollbackIfActive(session);
            throw unexpected;
        }
    }

    /**
     * A tool that mutates data and then throws partway through must not leave
     * those mutations to be silently committed by HibernateSessionFilter's
     * end-of-request commit, since this resource always converts the
     * exception into a normal (non-exceptional) JSON-RPC response rather than
     * letting it propagate. Rolling back here, before that response is built,
     * is what makes every tool call's failure atomic. A no-op if nothing was
     * actually mutated.
     */
    private void rollbackIfActive(Session session) {
        try {
            if (session.getTransaction() != null && session.getTransaction().isActive()) {
                session.getTransaction().rollback();
            }
        } catch (RuntimeException rollbackFailure) {
            rollbackFailure.printStackTrace(System.err);
        }
    }

    private ObjectNode toolSuccessResult(Object value) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = mapper.createArrayNode();
        ObjectNode textBlock = mapper.createObjectNode();
        textBlock.put("type", "text");
        textBlock.put("text", toJsonText(value));
        content.add(textBlock);
        result.set("content", content);
        // The MCP spec requires structuredContent to be a JSON object; a tool that returns a
        // bare list would otherwise fail client-side schema validation and lose the text block
        // too (see docs/MCP-Feedback.md P-1). Every tool is expected to wrap list results itself
        // (e.g. {"days": [...]}), but this is a last-resort guard against that rule slipping.
        JsonNode structured = mapper.valueToTree(value);
        if (structured.isObject()) {
            result.set("structuredContent", structured);
        }
        result.put("isError", false);
        return result;
    }

    private ObjectNode toolErrorResult(String code, String message) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = mapper.createArrayNode();
        ObjectNode textBlock = mapper.createObjectNode();
        textBlock.put("type", "text");
        textBlock.put("text", code + ": " + message);
        content.add(textBlock);
        result.set("content", content);
        result.put("isError", true);
        return result;
    }

    private String toJsonText(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private ObjectNode successResponse(JsonNode id, JsonNode result) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", result);
        return response;
    }

    private ObjectNode errorResponse(JsonNode id, int code, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        ObjectNode error = mapper.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        response.set("error", error);
        return response;
    }
}
