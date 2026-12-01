#include <cassert>

int main() {
    int a = 7;
    int b = 2;

    assert(a / b == 3);
    assert(a % b == 1);

    return 0;
}
