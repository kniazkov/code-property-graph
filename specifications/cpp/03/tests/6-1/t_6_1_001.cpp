#include <cassert>

int main() {
    int x = 0;
    x = 1;
    x = x + 1;
    assert(x == 2);
    return 0;
}
