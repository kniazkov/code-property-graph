#include <cassert>

int main() {
    int sum = 0;
    for (int i = 0; i < 5; i++) {
        if (i % 2 == 0) continue;
        sum += i;
    }
    assert(sum == 4);
    return 0;
}
