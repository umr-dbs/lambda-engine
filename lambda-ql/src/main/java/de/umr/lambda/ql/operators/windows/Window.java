/*
 * Copyright (c) 2014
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
package de.umr.lambda.ql.operators.windows;

/**
 * An aggregation window.
 *
 * @author Marc Seidemann
 */
public interface Window {

    /**
     * Returns the size of the window.
     *
     * @return the size of the window
     */
    long getSize();
    /**
     * Returns the jump size of the window.
     *
     * @return the jump size of the window
     */
    long getJumpSize();
}
