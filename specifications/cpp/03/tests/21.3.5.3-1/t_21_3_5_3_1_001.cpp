#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.assign(std::string("cd"));
    assert(s == "cd");
    return 0;
}
