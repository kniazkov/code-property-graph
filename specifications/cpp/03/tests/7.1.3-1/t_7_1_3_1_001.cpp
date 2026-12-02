#include <cassert>

typedef int MILES, *KLICKSP;

int main() {
    MILES distance = 5;
    int value = 3;
    KLICKSP metricp = &value;
    assert(distance == 5);
    assert(*metricp == 3);
    return 0;
}
