#include <cassert>
#include <string>

int main() {
    assert("ab" != std::string("cd"));
    return 0;
}
