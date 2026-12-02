#include <cassert>

int main() {
    int i = 0;
    for (;;) {
        i++;
        if (i == 3) break;
    }
    assert(i == 3);
    return 0;
}
