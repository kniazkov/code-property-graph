#include <sstream>

int main() {
    std::ostringstream os;
    os.width(5);
    os << "ab";
    return (os.str() == "   ab" && os.width() == 0) ? 0 : 1;
}
