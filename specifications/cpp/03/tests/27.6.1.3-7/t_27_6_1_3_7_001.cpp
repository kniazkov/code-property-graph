#include <cstring>
#include <sstream>

int main() {
    std::istringstream is("ab,cd");
    char buf[8];
    is.get(buf, 8, ',');
    return (std::strcmp(buf, "ab") == 0) ? 0 : 1;
}
