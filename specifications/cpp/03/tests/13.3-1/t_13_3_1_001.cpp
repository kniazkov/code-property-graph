#include <cassert>

int pick(int) { return 1; }
int pick(double) { return 2; }

int main() {
    assert(pick(1) == 1);
    assert(pick(1.5) == 2);
    return 0;
}
