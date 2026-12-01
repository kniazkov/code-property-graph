#include <cassert>

int main() {
    int a[3] = {10, 20, 30};
    a[1] = 25;

    assert(a[1] == 25);
    assert(a[1] == *(a + 1));
    assert(1[a] == a[1]);

    return 0;
}
