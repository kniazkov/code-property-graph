#include <cassert>

int main() {
    int x = 0;
    for (int i = 0; i < 5; i++) {
        if (i == 2) break;
        x++;
    }
    assert(x == 2);
    return 0;
}
