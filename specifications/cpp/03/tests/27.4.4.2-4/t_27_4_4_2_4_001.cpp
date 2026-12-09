#include <sstream>

int main() {
    std::ostringstream os;
    std::streambuf* b = os.rdbuf();
    return (b != 0) ? 0 : 1;
}
