#include <cassert>

int main() {
    int x = 0;
    if (int y = 1) {
        x = y;
    }
    assert(x == 1);
    return 0;
}
