#include <cassert>
#include <string>

int main() {
    assert(std::string("ab") < "ac");
    return 0;
}
