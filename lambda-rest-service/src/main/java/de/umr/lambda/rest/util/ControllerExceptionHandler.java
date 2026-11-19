package de.umr.lambda.rest.util;

import com.fasterxml.jackson.core.io.JsonEOFException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import de.umr.event.ex.EPException;
import de.umr.event.ex.EPRuntimeException;
import de.umr.lambda.ql.lang.QueryParseException;
import de.umr.lambda.rest.StreamNameNotFoundException;
import de.umr.lambda.rest.controller.common.request.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.text.ParseException;
import java.util.AbstractMap;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 
 */
@ControllerAdvice
public class ControllerExceptionHandler {
	
	private static final Logger log = LoggerFactory.getLogger(ControllerExceptionHandler.class);

	@ExceptionHandler({ParseException.class,QueryParseException.class})
	public void queryParseError(Exception ex, HttpServletResponse response) throws IOException {
		log.info("Unable to parse query string." ,ex );
		response.sendError(HttpStatus.BAD_REQUEST.value(), ex.getMessage());
	}

	@ExceptionHandler({	IllegalArgumentException.class,EPRuntimeException.class})
	public void querySemanticError(Exception ex, HttpServletResponse response) throws IOException {
		log.info("Illegal query." ,ex );
		response.sendError(HttpStatus.BAD_REQUEST.value(), ex.getMessage());
	}
	
	@ExceptionHandler({JsonMappingException.class})
	public void requestParseError(JsonMappingException ex, HttpServletResponse response) throws IOException {
		log.info("Unable to parse request." ,ex );
		response.sendError(HttpStatus.BAD_REQUEST.value(), ex.getMessage());
	}

	@ExceptionHandler({JsonEOFException.class})
	public void requestParseError(JsonEOFException ex, HttpServletResponse response) throws IOException {
		log.info("Unable to parse request." ,ex );
		response.sendError(HttpStatus.BAD_REQUEST.value(), "Unexpected end-of-input: expected close marker for Object");
	}

	@ExceptionHandler({MethodArgumentTypeMismatchException.class})
	public void requestParseError(MethodArgumentTypeMismatchException ex, HttpServletRequest request, HttpServletResponse response) throws IOException {
		String message = String.format("Unable to parse query parameter %s=%s. Expected type: %s", ex.getName(), ex.getValue(), ex.getParameter().getParameterType());
		
		List<Map.Entry<String, List<String>>> mappedParams = request.getParameterMap().entrySet().stream()
				.map( e -> new AbstractMap.SimpleEntry<>(e.getKey(), Arrays.asList(e.getValue())))
				.collect(Collectors.toList());

		log.info("Unable to parse query parameter {}={}. Parameters: {}, QueryString: {}" , ex.getName(), ex.getValue(), mappedParams, request.getQueryString(), ex );
		response.sendError(HttpStatus.BAD_REQUEST.value(), message);
	}
	
	@ExceptionHandler({HttpMessageNotReadableException.class, ValueInstantiationException.class})
	public void requestParseError(HttpMessageNotReadableException ex, HttpServletResponse response) throws IOException {
		String message = ex.getMessage();
		log.info("Unable to parse request: {}", message, ex );
		if ( ex.getMostSpecificCause() instanceof InvalidFormatException ) {
			InvalidFormatException ife = (InvalidFormatException) ex.getMostSpecificCause();
			var t = ife.getMessage();
			message = String.format("Illegal value %s. Expected type: %s", ife.getValue(), ife.getTargetType());
		}
		try {
			if (ex.getCause() instanceof JsonMappingException || ex.getCause() instanceof ValueInstantiationException) {
				Class<?> clazz;
				if (ex.getCause() instanceof ValueInstantiationException) {
					ValueInstantiationException vex = (ValueInstantiationException) ex.getCause();
					clazz = vex.getType().getRawClass();
				} else {
					JsonMappingException jex = (JsonMappingException) ex.getCause();

					var path = jex.getPath();
					if(path == null){
						response.sendError(HttpStatus.BAD_REQUEST.value(), message);
					}

					Object ob = path.get(0).getFrom();
					clazz = ob.getClass();
				}
				if (clazz == QueryRequest.Builder.class) {
					message = "Wrong json format, make sure query is spelled correctly and is not null";
				} else if (clazz == CreateStreamRequest.Builder.class) {
					message = "Wrong json format, make sure name and schema are spelled correctly and are not null";
				} else if (clazz == ChronicleDBInsertRequest.Builder.class) {
					message = "Wrong json format, make sure name and events are spelled correctly and name is not null";
				} else if (clazz == SchemaRequest.Builder.class) {
					message = "Wrong json format, make sure query is spelled correctly and is not null";
				} else if (clazz == RegisteredQueryRequest.RegisteredQueryRequestBuilder.class) {
					message = "Wrong json format, make sure startTime or endTime are spelled correctly";
				} else if (clazz == QueryRegistrationRequest.QueryRegistrationRequestBuilder.class) {
					message = "Wrong json format, make sure queryId and query are spelled correctly and are not null";
				} else if (clazz == JEPCCreateQueryRequest.Builder.class) {
					message = "Wrong json format, make sure name and query are spelled correctly and are not null";
				} else if (clazz == JEPCInsertRequest.Builder.class) {
					message = "Wrong json format, make sure name and events are spelled correctly and name is not null";
				}
				response.sendError(HttpStatus.BAD_REQUEST.value(), message);
				return;
			}
		} catch (Exception ignored){
		}
		if(message != null && message.contains("Unexpected close marker '}': expected ']'")){
			message = "Unexpected close Marker '}': expected ']'";
		} else if (message != null && message.contains("JSON parse error: Unexpected end-of-input:")){
			message = "JSON parse error: Unexpected end-of-input: Make sure that each brace is closed";
		} else if(message != null && message.contains("Unexpected close marker ']': expected '}'")){
			message = "Unexpected close marker ']': expected '}'";
		}
		else {
			log.error("Unresolved exception while processing request." ,ex);
			response.sendError(HttpStatus.INTERNAL_SERVER_ERROR.value());
			return;
		}
		response.sendError(HttpStatus.BAD_REQUEST.value(), message);
	}

	@ExceptionHandler({StreamNameNotFoundException.class})
	public void insertParseError(StreamNameNotFoundException ex, HttpServletResponse response) throws IOException {
		log.info("Unable to parse insert request. " + ex.getMessage() );
		response.sendError(HttpStatus.NOT_FOUND.value(), ex.getMessage());
	}

	@ResponseStatus(value = HttpStatus.INTERNAL_SERVER_ERROR, reason = "Please try again later.")
	@ExceptionHandler({IOException.class,IllegalStateException.class,EPException.class})
	public void ioError(Exception ex) {
		log.error("Error processing request.",ex);
	}
}
