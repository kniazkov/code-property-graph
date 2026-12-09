#include <sstream>

int main() {
    std::ostringstream os;
    os << "a" << std::endl;
    return (os.str() == "a\n") ? 0 : 1;
}
