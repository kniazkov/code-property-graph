#include <cassert>
#include <algorithm>

int main() {
    int a[] = {1, 2, 3};
    int* p = std::find(a, a + 3, 2);
    assert(*p == 2);
    return 0;
}
