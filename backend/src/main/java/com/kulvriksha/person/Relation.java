package com.kulvriksha.person;

/** How a new/linked person relates to the anchor person ("target is anchor's ..."). */
public enum Relation { PARENT, CHILD, SPOUSE, SIBLING,
    /** Only in link requests: both cards are the same person. */
    SAME }
