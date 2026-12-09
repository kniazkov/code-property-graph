#include <sstream>

int main() {
    std::ostringstream os;
    os << "a" << std::ends;
    return (os.str().size() == 2 && os.str()[1] == '\0') ? 0 : 1;
}
