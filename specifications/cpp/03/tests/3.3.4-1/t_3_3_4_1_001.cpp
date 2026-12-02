#include <cassert>

int main() {
    int n = 0;
    goto skip;
    n = 1;
skip:
    assert(n == 0);
    return 0;
}
