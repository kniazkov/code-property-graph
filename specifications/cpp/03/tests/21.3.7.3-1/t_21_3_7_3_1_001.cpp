#include <cassert>
#include <string>

int main() {
    assert(std::string("ab") != std::string("cd"));
    return 0;
}
