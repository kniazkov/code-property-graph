#include <cassert>

int main() {
    // /* and */ are ordinary here
    int value = 1;
    /* // is ordinary here */
    value = value + 1;
    assert(value == 2);
    return 0;
}
