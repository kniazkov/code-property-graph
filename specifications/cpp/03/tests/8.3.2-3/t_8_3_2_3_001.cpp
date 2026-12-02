#include <cassert>

int main() {
    int i = 3;
    int& r = i;
    assert(&r == &i);
    return 0;
}
