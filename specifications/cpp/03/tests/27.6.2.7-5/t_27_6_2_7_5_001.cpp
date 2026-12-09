#include <sstream>

int main() {
    std::ostringstream os;
    os << "a" << std::flush;
    return (os.str() == "a") ? 0 : 1;
}
