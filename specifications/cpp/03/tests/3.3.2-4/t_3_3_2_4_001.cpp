#include <cassert>

int main() {
    int sum = 0;
    for (int i = 0; i < 3; ++i) {
        sum += i;
    }
    if (int k = 5) {
        sum += k;
    }
    assert(sum == 8);
    return 0;
}
