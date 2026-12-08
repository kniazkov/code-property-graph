#include <algorithm>
#include <cassert>

int counter = 0;
int next() { return ++counter; }

int main() {
    int a[2] = {0, 0};
    std::generate(a, a + 2, next);
    assert(counter == 2);
    return 0;
}
