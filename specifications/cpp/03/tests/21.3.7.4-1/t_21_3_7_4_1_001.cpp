#include <cassert>
#include <string>

int main() {
    assert(std::string("ab") < std::string("ac"));
    return 0;
}
