#include <cassert>

int max(int a, int b) { return a > b ? a : b; }

int main() {
    assert(max(2, 3) == 3);
    return 0;
}
