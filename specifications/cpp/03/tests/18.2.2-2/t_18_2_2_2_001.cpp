#include <cassert>
#include <climits>

int main() {
    assert(INT_MIN < 0);
    assert(INT_MIN < INT_MAX);
    return 0;
}
