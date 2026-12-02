#include <cassert>

int first = 1;
int second = first + 1;

int main() {
    assert(second == 2);
    return 0;
}
