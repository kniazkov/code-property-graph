#include <algorithm>
#include <cassert>

int value = 5;
int five() { return value; }

int main() {
    int a[2] = {0, 0};
    std::generate(a, a + 2, five);
    assert(a[0] == 5);
    assert(a[1] == 5);
    return 0;
}
