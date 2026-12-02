#include <cassert>

static int internal_value = 1;
extern int external_value;
int external_value = 2;

int main() {
    assert(internal_value + external_value == 3);
    return 0;
}
