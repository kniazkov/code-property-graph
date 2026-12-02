#include <cassert>

int main() {
    int a[][2] = {{1, 2}, {3, 4}};
    assert(a[1][0] == 3);
    return 0;
}
