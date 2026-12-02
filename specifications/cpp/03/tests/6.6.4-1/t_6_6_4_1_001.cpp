#include <cassert>

int main() {
    int x = 0;
    goto target;
    x = 1;
target:
    assert(x == 0);
    return 0;
}
