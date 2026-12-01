#include <cassert>

int depth(int n) {
    int value = n;
    if (n == 0) {
        return value;
    }
    return depth(n - 1) + value;
}

int main() {
    assert(depth(3) == 6);
    return 0;
}
