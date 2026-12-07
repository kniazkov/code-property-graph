#include <cassert>
#include <sstream>

int main() {
    std::wostringstream out;
    out << 42;
    assert(out.str() == L"42");
    return 0;
}
