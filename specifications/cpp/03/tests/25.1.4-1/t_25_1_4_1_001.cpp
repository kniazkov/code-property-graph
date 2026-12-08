#include <algorithm>
#include <cassert>

int main() {
    int a[4] = {5, 6, 7, 8};
    int b[2] = {7, 9};
    assert(std::find_first_of(a, a + 4, b, b + 2) == a + 2);
    return 0;
}
