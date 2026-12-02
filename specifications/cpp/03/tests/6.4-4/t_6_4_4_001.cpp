#include <cassert>

int main() {
    int x = 0;
    if (int y = 3) {
        x = y;
    }
    assert(x == 3);
    return 0;
}
