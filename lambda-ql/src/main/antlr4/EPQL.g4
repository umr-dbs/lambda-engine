/*
 * Copyright (c) 2017
 * Database Research Group, University of Marburg.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
grammar EPQL;

@header {
    package de.umr.lambda.ql.lang.generated;
}

// Parser entry
// start : (statement) (SEMICOLON statement)* (SEMICOLON)? ;
start : queryStatement (SEMICOLON)? EOF ;

// Generic statement
statement 
  : queryStatement
  | ddlStatement
  ;

ddlStatement
  : createStreamStatement
  | dropStreamStatement
  | insertEventStatement
  ;

queryStatement
  : sfwQuery #QuerySFW
  | queryStatement UNION (all=ALL) queryStatement #QueryUnion
  | queryStatement EXCEPT (all=ALL)? queryStatement #QueryExcept
  ;
  
  // An outer query
sfwQuery
  : selectClause sourceClause (whereClause)? (extrapolationClause)? (resamplingClause)? (patternMatchingClause)?
     (groupByClause)? (withinClause)? (windowClause)? (orderByClause)? (limitClause)?
  ;

// Source clause — either a named stream/subquery reference or an inline MATCH schema definition
sourceClause
  : fromClause
  | matchClause
  ;

// SELECT clause
selectClause : SELECT (dist=DISTINCT)? (asterisk='*' | projections=projectionList);

// FROM clause
fromClause
  : FROM innerQuery (',' innerQuery)*
  ;

matchClause
  : FROM 'MATCH('matchClauseAtom (','matchClauseAtom)*')'
  ;

matchClauseAtom
  : variable':'(FLOAT|DOUBLE|GEOMETRY|STRING_TYPE|BOOLEAN|SHORT|INTEGER|LONG|BYTE)
  ;

// WHERE clause
whereClause: WHERE expression;

// GROUP BY clause
groupByClause : GROUP BY variable (',' variable)* (havingClause)?;

// HAVING clause
havingClause: HAVING expression;

// LIMIT clause
limitClause : LIMIT num=NUMBER;

// ORDER BY clause
orderByClause : ORDER BY orderByList;

// WITHIN clause
withinClause: WITHIN '(' begin=timeExpression ',' end=timeExpression ')';

// WINDOW clause
windowClause: WINDOW '('
    ( COUNT count=NUMBER (EVENT|EVENTS) ( JUMP countJump=NUMBER (EVENT|EVENTS) )? |
    TIME ( time=timeNumber ) ( JUMP timeJump=timeNumber )? ) ')';

// PATTERN MATCHING clause
patternMatchingClause
  : matchRecognizeClause
  | gPatternClause
  | xPatternClause
  ;

// ///////////////////////////////////////////////////////////////////////////////////
// FROM
// ///////////////////////////////////////////////////////////////////////////////////

// Inner query, i.e. a data source
innerQuery
  :  '(' queryStatement ')' (AS)? name=identifier #InnerQueryQueryRule
  | '(' join=joinClause ')' (AS)? (name=identifier)? #InnerQueryJoinRule
  | name=identifier ((AS)? alias=identifier)? #InnerQueryStreamRule
  ;

// JOIN clause
joinClause
  : source1=innerQuery JOIN source2=innerQuery ON '(' expression ')'
  | source1=innerQuery JOIN source2=innerQuery USING '(' jIdent=identifier ')'
  ;
  
// Keywords that may also be attributes
varkeywords : (TIME);

// Identifiers such as names and any non-reserved keywords
identifier : ID_CHAR|ID;

// variable
variable: (prefix=identifier '.')? (name = identifier | varkeywords);

// ///////////////////////////////////////////////////////////////////////////////////
// SELECT
// ///////////////////////////////////////////////////////////////////////////////////

// An attribute definition within a projection
projectionAttribute : exp=expression (AS rename=identifier)?;

// A list of projected attributes
projectionList: projectionAttribute (',' projectionAttribute)*;

// ///////////////////////////////////////////////////////////////////////////////////
// WITHIN / WINDOW
// ///////////////////////////////////////////////////////////////////////////////////

// TimeExpression
timeExpression
  : NOW # TimeNow
  | timeNumber # TimeConstant
  | left=timeExpression op=(ADD|SUBTRACT) right=timeExpression # TimeCalc
  ;

timeNumber
  : num=NUMBER ( ms=( MILLISECOND | MILLISECONDS ) | sec=( SECOND | SECONDS ) | min=( MINUTE | MINUTES ) | hour=( HOUR | HOURS ) | day=( DAY | DAYS ) | week=( WEEK | WEEKS ) )
  ;

// ///////////////////////////////////////////////////////////////////////////////////
// ORDER BY
// ///////////////////////////////////////////////////////////////////////////////////

// Attribute order by entry
orderByEntry : variable (ASC|DESC)?;

// List of order by entries
orderByList: orderByEntry (',' orderByEntry)*;

// ////////////////////////////////////////////////////////////////////////////////////////
// PATTERN MATCHING
// ////////////////////////////////////////////////////////////////////////////////////////

matchRecognizeClause
    : MATCH_RECOGNIZE '(' measureClause patternClause defineClause (partitionBy)? (patternWindow)? ')'
    ;

patternClause
    : PATTERN patternDefinition+
    ;

patternDefinition
    :  patternAtomList 
    | '(' subpattern=patternDefinition ')' (asterisk='*'|plus='+')?
    ;

patternAtomList
    : patternAtom (patternAtom)*
    ;

patternAtom
    : name=ID_CHAR (asterisk='*'|plus='+')?
    ;

defineClause
    : DEFINE symbolDefinition (',' symbolDefinition)*
    ;

symbolDefinition
    : symbol=ID_CHAR AS exp=expression
    ;

measureClause
    : MEASURES measureAttributes = measureAttributeList
    ;

measureAttributeList
    : measureAttribute (',' measureAttribute)*
    ;

measureAttribute
    : op=identifier '(' symbol=ID_CHAR '.' attr=identifier ')'  AS rename=identifier  #MeasureAttributeFunc
    | symbol=ID_CHAR '.' attr=identifier AS rename=identifier #MeasureAttributePlain
    ;

patternWindow
    : WITHIN time=timeNumber
    ;

partitionBy: PARTITION BY variable (',' variable)*;

// ////////////////////////////////////////////////////////////////////////////////////////
// EXTRAPOLATION
// ////////////////////////////////////////////////////////////////////////////////////////
extrapolationClause
    : EXTRAPOLATE '(' deltaT = timeNumber (dedupClause)? (exConditionClause)? (exFieldClause)? (partitionBy)? ')'
    ;

extrapolationType
	: LVCF
	| LINEAR
	;

exFieldClause
	: FIELDS fields = exFieldList
	;

exFieldList
	: exField (',' exField)*
	;

exConditionClause
    : IF expression
    ;

dedupClause
    : DEDUP '=' value=(TRUE | FALSE)
    ;

exField:
	name = variable '=' type = extrapolationType
	;

// ////////////////////////////////////////////////////////////////////////////////////////
// RESAMPLING
// ////////////////////////////////////////////////////////////////////////////////////////
resamplingClause
    : RESAMPLE '(' interval = timeNumber (referenceTimestamp = timeNumber)? (inFieldClause)? ')'
    ;

interpolationMethod
	: LVCF
	| LINEAR
	;

inFieldClause
	: FIELDS fields = inFieldList
	;

inFieldList
	: inField (',' inField)*
	;

inField:
	name = variable '=' type = interpolationMethod
	;

// ////////////////////////////////////////////////////////////////////////////////////////
// GROUP PATTERNS
// ////////////////////////////////////////////////////////////////////////////////////////

gPatternClause : GPATTERN '(' groupPatternDefinition ')';
xPatternClause : XPATTERN '(' groupPatternDefinition ')';

interpolationType: LVCF | EXTRAPOLATE | INTERPOLATE;
groupPatternDefinition
    : CONDITION exp=expression MEMBERS members=NUMBER DURATION duration=timeNumber GRANULARITY granularity=timeNumber TIMEOUT timeout=timeNumber partition=partitionBy INTERPOLATION interpolation=interpolationType
    ;


// ////////////////////////////////////////////////////////////////////////////////////////
// EXPRESSIONS
// ////////////////////////////////////////////////////////////////////////////////////////

// A simple subquery
// subQuery
//   : '(' statement ')' #SubqueryStatement
//   | '(' join=joinClause ')' #SubqueryJoin
//   ;


 expression
   : atom #ExpressionAtom
  | COUNT '('  (asterisk='*' | exp=expression )  ')' #ExpressionCount
// Function
  | op=identifier '(' args=expressionList ')' #ExpressionGenericFunction
// Arithmetic Infix Function
  | left=expression op=(MULTIPLY|DIVIDE|MODULO) right=expression #ExpressionArithMult
  | left=expression op=(ADD|SUBTRACT) right=expression  #ExpressionArithAdd
// Comparison
  | left=expression cmp=(EQUALS | NOT_EQUALS | GREATER | LESS | GREATER_EQUALS | LESS_EQUALS | LIKE) right=expression #ExpressionComp
 // Bool
   | value=expression negate=NOT? BETWEEN left=expression AND right=expression # ExpressionBoolBetween
//  | res=subQuery #ExpressionSubQuery
//  | left=aExp negate=NOT? IN interval #ExpressionBoolIn
//  | EXISTS subQuery #ExpressionBoolExists
  | NOT input=expression #ExpressionBoolNegated
  | left=expression AND right=expression #ExpressionBoolAnd
  | left=expression OR right=expression #ExpressionBoolOr
  | '(' expression ')' #ExpressionParenthesis
  ;

// Atomic expression
atom
  :   atomAttribute
  |  prevAtomAttribute
  |  atomConstant
  ;

atomAttribute
   : variable
   ;
   
prevAtomAttribute
  : PREV '(' var=variable  (',' num=NUMBER)? ')' 
  ;

atomConstant
  : boolConstant
  | numberConstant
  | stringConstant
  | spatialConstant;

boolConstant
  : TRUE
 | FALSE
 ;

numberConstant
  : NUMBER
  ;
  
stringConstant
  :  STRING_SINGLE_QUOTED
  | STRING
  ;
  
spatialConstant
  : POINT_DEF
  | LINESTRING_DEF
  | POLYGON_DEF
  ;
					
POINT_DEF     : P O I N T POINT_TEXT;
LINESTRING_DEF: L I N E S T R I N G LINESTRING_TEXT;
POLYGON_DEF   : P O L Y G O N POLYGON_TEXT;

POINT_TEXT: EMPTY_GEOMETRY | ('(' COORDINATE ')');
LINESTRING_TEXT: EMPTY_GEOMETRY | ('(' COORDINATE (',' COORDINATE)* ')');
POLYGON_TEXT: EMPTY_GEOMETRY | ('(' LINESTRING_TEXT (',' LINESTRING_TEXT)* ')');

COORDINATE: WS* NUMBER WS+ NUMBER WS*;
  
 expressionList
   : expression (',' expression)*
   ;

// ////////////////////////////////////////////////////////////////////////////////////////
// END EXPRESSIONS
// ////////////////////////////////////////////////////////////////////////////////////////  
  
// Interval
// syntax: {([} a1,...,an {)]}  for interval lists
//         {([} a1 : an {)]}          for interval ranges

//interval
//  : '(' aExpList ')' # IntervalList
//  | open=( '(' | '[' ) a=aExp ':' b=aExp close=( ')' | ']' ) # IntervalRange
//  ;


 // ===============================================================================
 // =========================== Data Definition language ==========================
 // ===============================================================================

dropStreamStatement
  : DROP STREAM name=identifier
  ;

// Create stream statement
createStreamStatement
  : CREATE STREAM name=identifier '(' attributeDefinitionList ')'
  ;

attributeDefinitionList
  : attributeDefinition (',' attributeDefinitionList)*
  ;

attributeDefinition
  : identifier dataTypeDefinition (NOT NULL)?
  ;

dataTypeDefinition
  : INTEGER #IntegerDataType
  | BOOLEAN #BooleanDataType
  | BYTE #ByteDataType
  | SHORT #ShortDataType
  | LONG # LongDataType
  | FLOAT #FloatDataType
  | DOUBLE #DoubleDataType
  | GEOMETRY #GeometryDataType
  | STRING_TYPE #StringDataType
  ;

// Insert statement
insertEventStatement
  : INSERT INTO name=identifier VALUES '(' attributeList ')'
  ;

attributeList
  : atomConstant (',' attributeList)?
  ;
  
/**
 * LEXER RULES
 */

// Quoted strings, atomics and whitespaces
fragment ESCAPED_DOUBLE_QUOTE : '\\"';
fragment ESCAPED_SINGLE_QUOTE : '\\\'';
fragment DIGIT: [0-9];

// Quoted strings, atomics and whitespaces
STRING: '"' ( ESCAPED_DOUBLE_QUOTE | ~('\n'|'\r') )*? '"';
STRING_SINGLE_QUOTED: '\'' ( ESCAPED_SINGLE_QUOTE | ~('\n'|'\r') )*? '\'';
NUMBER: ('-')? (DIGIT+ | DIGIT* '.' DIGIT+) ('f'|'F'|'d'|'D')?;
WS: [ \t\r\n]+ -> skip; // Discard whitespaces
SEMICOLON : ';';
COMMA: ',';

// COUNT keyword
COUNT: C O U N T;

// Spatial keywords
EMPTY_GEOMETRY: E M P T Y;

// Artihmetic operators
ADD : '+';
SUBTRACT : '-';
MULTIPLY : '*';
DIVIDE : '/';
MODULO : '%';

// Relational operators
EQUALS : '=';
NOT_EQUALS : '!=' | '<>';
GREATER : '>';
LESS : '<';
GREATER_EQUALS : '>=' | '!<';
LESS_EQUALS : '<=' | '!>';

// Literal tokens for case-insensitive keywords
fragment A : 'A' | 'a';
fragment B : 'B' | 'b';
fragment C : 'C' | 'c';
fragment D : 'D' | 'd';
fragment E : 'E' | 'e';
fragment F : 'F' | 'f';
fragment G : 'G' | 'g';
fragment H : 'H' | 'h';
fragment I : 'I' | 'i';
fragment J : 'J' | 'j';
fragment K : 'K' | 'k';
fragment L : 'L' | 'l';
fragment M : 'M' | 'm';
fragment N : 'N' | 'n';
fragment O : 'O' | 'o';
fragment P : 'P' | 'p';
fragment Q : 'Q' | 'q';
fragment R : 'R' | 'r';
fragment S : 'S' | 's';
fragment T : 'T' | 't';
fragment U : 'U' | 'u';
fragment V : 'V' | 'v';
fragment W : 'W' | 'w';
fragment X : 'X' | 'x';
fragment Y : 'Y' | 'y';
fragment Z : 'Z' | 'z';

// Logical operators
TRUE: T R U E;
FALSE: F A L S E;
ALL : A L L;
AND : A N D;
ANY : A N Y;
BETWEEN : B E T W E E N;
EXISTS : E X I S T S;
IN : I N;
LIKE : L I K E;
NOT : N O T;
OR : O R;
IS_NULL : I S ' ' N U L L;
UNIQUE : U N I Q U E;

// QL keywords
SELECT : S E L E C T;
DISTINCT: D I S T I N C T;
FROM: F R O M;
WHERE: W H E R E;
AS: A S;
GROUP: G R O U P;
BY: B Y;
HAVING: H A V I N G;
LIMIT: L I M I T;
JOIN: J O I N;
ON: O N;
USING: U S I N G;
ORDER: O R D E R;
UNION: U N I O N;
EXCEPT: E X C E P T;
WITHIN: W I T H I N;
WINDOW: W I N D O W;
JUMP: J U M P;
PATTERN: P A T T E R N;
DEFINE: D E F I N E;
NOW : N O W;
PARTITION: P A R T I T I O N;
PREV: P R E V;

// DDL keywords
DROP: D R O P;
CREATE: C R E A T E;
STREAM: S T R E A M;
NULL: N U L L;
INSERT: I N S E R T;
INTO: I N T O;
VALUES: V A L U E S;

// Ordering keywords
ASC: A S C;
DESC: D E S C;

// WindowExpression keywords
MILLISECONDS : M I L L I S E C O N D S;
MILLISECOND : M I L L I S E C O N D;
MINUTES : M I N U T E S;
MINUTE : M I N U T E;
SECONDS : S E C O N D S;
SECOND : S E C O N D;
HOURS : H O U R S;
HOUR : H O U R;
DAYS : D A Y S;
DAY : D A Y;
WEEKS : W E E K S;
WEEK : W E E K;

// JEPC datatypes
BOOLEAN : B O O L E A N;
BYTE : B Y T E;
SHORT : S H O R T;
INTEGER : I N T E G E R;
LONG : L O N G;
FLOAT : F L O A T;
DOUBLE : D O U B L E;
STRING_TYPE : S T R I N G;
GEOMETRY : G E O M E T R Y;

// Pattern keywords
MEASURES: M E A S U R E S;
MATCH_RECOGNIZE: M A T C H '_' R E C O G N I Z E;

// EXTRAPOLATION keywords
FIELDS: F I E L D S;

// Group pattern keywords
GPATTERN : G P A T T E R N;
XPATTERN : X P A T T E R N;
CONDITION : C O N D I T I O N;
MEMBERS : M E M B E R S;
DURATION : D U R A T I O N;
GRANULARITY : G R A N U L A R I T Y;
TIMEOUT : T I M E O U T;

INTERPOLATION: I N T E R P O L A T I O N;
LVCF: L V C F;
IF: I F;
DEDUP: D E D U P;
EXTRAPOLATE: E X T R A P O L A T E;
INTERPOLATE: I N T E R P O L A T E;
RESAMPLE: R E S A M P L E;
LINEAR: L I N E A R;

EVENTS : E V E N T S;
EVENT : E V E N T;
TIME : T I M E;

ID:[a-zA-Z][a-zA-Z0-9_]+; // Non-Keyword identifiers
ID_CHAR:[a-zA-Z]; // Non-Keyword identifiers

DATE:[0-9][0-9]'.'[0-9][0-9]'.'[0-9][0-9][0-9][0-9]; // Date format

//For Attention index
MATCH : M A T C H;