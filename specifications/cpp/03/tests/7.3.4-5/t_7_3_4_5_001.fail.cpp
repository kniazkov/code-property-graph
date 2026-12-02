namespace D { void f(int); }
namespace E { void f(int); }
using namespace D;
using namespace E;

int main() {
    f(1);
    return 0;
}
