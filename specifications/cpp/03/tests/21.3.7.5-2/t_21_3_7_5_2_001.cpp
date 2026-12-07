#include <cassert>
#include <string>

int main() {
    assert("ac" > std::string("ab"));
    return 0;
}
