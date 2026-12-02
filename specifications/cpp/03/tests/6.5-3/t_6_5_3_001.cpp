#include <cassert>

int main() {
    int x = 3;
    while (--x >= 0)
        int i = 0;
    assert(x == -1);
    return 0;
}
