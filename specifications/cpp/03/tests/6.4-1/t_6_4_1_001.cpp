#include <cassert>

int main() {
    int x = 1;
    if (x)
        int y = 2;
    assert(x == 1);
    return 0;
}
