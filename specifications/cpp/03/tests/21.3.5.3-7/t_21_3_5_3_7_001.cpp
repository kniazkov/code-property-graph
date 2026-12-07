#include <cassert>
#include <string>

int main() {
    std::string s;
    s.assign("cd");
    assert(s == "cd");
    return 0;
}
