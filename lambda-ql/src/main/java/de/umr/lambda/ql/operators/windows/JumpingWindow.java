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
 * Implementation of a jumping window.
 *
 * @author Marc Seidemann
 */
public class JumpingWindow implements Window {

    public enum Type {
        TIME, COUNT
    }

    /** The size of the window */
    private long size;
    /** The jump size */
    private long jumpSize;
    /** The window type */
    private Type type;

    /**
     * Creates a new fixed size jumping window.
     *
     * @param size the size of the window (jump equals 1 milliseconds/1 event)
     */
    public JumpingWindow(Type type,long size) {
        this.size = size;
        this.jumpSize = 1L;
        this.type = type;
    }

    public JumpingWindow(Type type, long size, long jumpSize) {
        this.size = size;
        this.jumpSize = jumpSize;
        this.type = type;
    }

    @Override
    public long getSize() {
        return size;
    }

    @Override
    public long getJumpSize() {
        return jumpSize;
    }

    public Type getType() {
        return type;
    }
}
